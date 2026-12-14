package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.ildaviewer.oscillabstract.beat.BeatState;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.beat.BeatClock;
import be.cmbsoft.livecontrol.midi.MidiTarget;
import processing.core.PConstants;

/**
 * The BPM panel of the Play tab, in the column on the right between the flash toggle and the recordings: the tempo,
 * a light for every beat of the bar, and the buttons to tap, halve and double the tempo, switch between manual and
 * auto mode, set the time signature and configure the beat detection.
 * <p>
 * Right-clicking the tap, halve, double or mode button maps it to a MIDI control. The mouse wheel over the tempo
 * changes it by 1 BPM (0.1 with Shift).
 */
public class BeatPanel
{
    public static final  int  TOP          = 180;
    public static final  int  WIDTH        = 276;
    private static final int  TEMPO_HEIGHT = 52;
    private static final int  LIGHTS_TOP   = TOP + TEMPO_HEIGHT + 6;
    private static final int  ROW1_TOP     = LIGHTS_TOP + LIGHT_HEIGHT + 12;
    private static final int  ROW2_TOP     = ROW1_TOP + ROW_HEIGHT + 8;
    private static final int  LIGHT_HEIGHT = 22;
    private static final int  ROW_HEIGHT   = 48;
    public static final  int  BOTTOM       = ROW2_TOP + ROW_HEIGHT;
    private static final int  GAP          = 8;
    private static final int  WIDE         = 132;
    private static final int  NARROW       = (WIDTH - WIDE - 2 * GAP) / 2;
    // The tap button lights up this long after a tap
    private static final long TAP_FLASH    = 120_000_000L;
    private static final int  DOWNBEAT     = 0xFFFFA028;
    private static final int  WARNING      = 0xFFDC7850;

    private final LiveControl parent;
    private final BeatClock   clock;
    private       String      hint;

    public BeatPanel(LiveControl parent, BeatClock clock)
    {
        this.parent = parent;
        this.clock = clock;
    }

    public void draw()
    {
        hint = null;
        BeatState state = clock.getState();
        drawTempo(state);
        drawLights(state);

        int     x        = x();
        long    now      = System.nanoTime();
        long    sinceTap = now - clock.getLastTap();
        boolean tapLit   = clock.getLastTap() != 0 && sinceTap >= 0 && sinceTap < TAP_FLASH;
        // Taps on the press, see mousePressed()
        button("TAP", x, ROW1_TOP, WIDE, tapLit, MidiTarget.BPM_TAP, 28,
            "Tap the tempo: the first tap is beat 1 (key " + tapKeyName() + ")");
        if (button("/2", x + WIDE + GAP, ROW1_TOP, NARROW, false, MidiTarget.BPM_HALVE, 24, "Halve the tempo"))
        {
            parent.halveTempo();
        }
        if (button("x2", x + WIDE + GAP + NARROW + GAP, ROW1_TOP, NARROW, false, MidiTarget.BPM_DOUBLE, 24,
            "Double the tempo"))
        {
            parent.doubleTempo();
        }

        boolean auto = clock.isAuto();
        if (button(auto ? "Auto" : "Manual", x, ROW2_TOP, WIDE, auto, MidiTarget.BPM_AUTO, 24,
            auto ? "Auto: follows the beat in the audio input. Click for manual"
                : "Manual: runs at the tapped tempo. Click to follow the audio input"))
        {
            parent.toggleBeatMode();
        }
        if (button(clock.getBeatsPerBar() + "/" + clock.getBeatUnit(), x + WIDE + GAP, ROW2_TOP, NARROW, false,
            null, 24, "Time signature"))
        {
            parent.chooseTimeSignature();
        }
        if (button("Setup", x + WIDE + GAP + NARROW + GAP, ROW2_TOP, NARROW, false, null, 18,
            "Configure the beat detection"))
        {
            parent.configureBeatDetection();
        }
        drawHint();
    }

    /**
     * The tempo, big, and how sure the detection is (in auto mode).
     */
    private void drawTempo(BeatState state)
    {
        UIConfig config = parent.getUiConfig();
        int      x      = x();
        boolean  over   = isOver(x, TOP, WIDTH, TEMPO_HEIGHT);
        if (over)
        {
            hint = "Mouse wheel: tempo up or down (Shift: by 0.1)";
        }
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(44));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        String tempo = String.format("%.1f", state.bpm());
        parent.text(tempo, x, TOP + TEMPO_HEIGHT / 2f - 4);
        float right = x + parent.textWidth(tempo) + 8;
        parent.textFont(parent.getFont(18));
        parent.text("BPM", right, TOP + TEMPO_HEIGHT / 2f + 6);

        if (clock.isAuto())
        {
            // Confidence bar, and whether the clock follows the music now
            boolean locked     = clock.isLocked();
            float   confidence = Math.max(0, Math.min(1, clock.getConfidence()));
            float   barX       = x + WIDTH - 90;
            float   barY       = TOP + 30;
            parent.noStroke();
            parent.fill(config.getIdleColor());
            parent.rect(barX, barY, 90, 8, 3);
            parent.fill(locked ? config.getActiveColor() : WARNING);
            parent.rect(barX, barY, 90 * confidence, 8, 3);
            parent.fill(locked ? config.getFontColor() : WARNING);
            parent.textFont(parent.getFont(14));
            parent.textAlign(PConstants.RIGHT, PConstants.BOTTOM);
            parent.text(locked ? "locked" : "listening...", x + WIDTH, barY - 4);
        }
    }

    /**
     * A light for every beat of the bar: the current one lit, the first one in another colour.
     */
    private void drawLights(BeatState state)
    {
        UIConfig config = parent.getUiConfig();
        int      beats  = Math.min(16, state.beatsPerBar());
        float    width  = (WIDTH - (beats - 1) * 4f) / beats;
        // Bright at the start of the beat, fading through it
        float fade = (float) Math.max(0.35, 1 - state.phase());
        for (int i = 0; i < beats; i++)
        {
            float   lightX  = x() + i * (width + 4);
            boolean current = i + 1 == state.beatInBar();
            parent.strokeWeight(1);
            parent.stroke(config.getForegroundColor());
            if (current)
            {
                int colour = i == 0 ? DOWNBEAT : config.getActiveColor();
                parent.fill(colour, 255 * fade);
            }
            else
            {
                parent.fill(config.getIdleColor());
            }
            parent.rect(lightX, LIGHTS_TOP, width, LIGHT_HEIGHT, 3);
        }
    }

    private int x()
    {
        return parent.width - RecordingsPanel.X_FROM_RIGHT;
    }

    /**
     * A button. Returns true when it's clicked; right-clicking learns its MIDI target, if it has one.
     */
    private boolean button(String label, float x, float y, float w, boolean lit, String target, int fontSize,
        String help)
    {
        UIConfig config   = parent.getUiConfig();
        boolean  over     = isOver(x, y, w, ROW_HEIGHT);
        boolean  clicked  = over && parent.isMouseClicked();
        boolean  learning = target != null && target.equals(parent.getMidiMapper().getLearningTarget());
        if (over)
        {
            hint = target == null ? help : help + ". Right-click: map to MIDI";
        }
        parent.strokeWeight(lit || learning ? 3 : 1);
        parent.stroke(learning ? config.getActiveColor() : over ? config.getMouseOverColor()
            : config.getForegroundColor());
        parent.fill(lit ? config.getForegroundColor() : config.getIdleColor());
        parent.rect(x, y, w, ROW_HEIGHT, 3);
        parent.fill(lit ? config.getActiveColor() : config.getFontColor());
        parent.textFont(parent.getFont(fontSize));
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        parent.text(label, x + w / 2, y + ROW_HEIGHT / 2f - 3);
        parent.strokeWeight(1);
        if (clicked && parent.mouseButton == PConstants.RIGHT)
        {
            if (target != null)
            {
                parent.learnMidi(target);
            }
            return false;
        }
        return clicked && parent.mouseButton == PConstants.LEFT;
    }

    private String tapKeyName()
    {
        String key = parent.getBeatSettings().getTapKey();
        return key == null || key.isEmpty() ? "none" : key.equals(" ") ? "Space" : key;
    }

    /**
     * What the control under the mouse does, under the panel.
     */
    private void drawHint()
    {
        if (hint == null)
        {
            return;
        }
        parent.fill(parent.getUiConfig().getFontColor(), 170);
        parent.textFont(parent.getFont(14));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text(hint, x(), BOTTOM + 4, WIDTH, 40);
    }

    private boolean isOver(float x, float y, float w, float h)
    {
        return parent.mouseX >= x && parent.mouseX < x + w && parent.mouseY >= y && parent.mouseY < y + h;
    }

    /**
     * Taps when the TAP button is pressed: on the press rather than the click (on the release), which would be late.
     *
     * @param time when the button was pressed, in {@link System#nanoTime()}
     */
    public void mousePressed(long time)
    {
        if (parent.mouseButton == PConstants.LEFT && isOver(x(), ROW1_TOP, WIDE, ROW_HEIGHT))
        {
            parent.tapTempo(time);
        }
    }

    /**
     * Changes the tempo when the mouse is over it.
     *
     * @param count the amount the wheel turned, positive is down (slower)
     * @param fine  by 0.1 BPM per notch rather than 1
     */
    public void mouseWheel(int count, boolean fine)
    {
        if (isOver(x(), TOP, WIDTH, TEMPO_HEIGHT))
        {
            double step = fine ? 0.1 : 1;
            parent.setTempo(Math.round((clock.getBpm() - count * step) / step) * step);
        }
    }

}
