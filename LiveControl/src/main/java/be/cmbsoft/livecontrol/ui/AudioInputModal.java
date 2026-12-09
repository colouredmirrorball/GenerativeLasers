package be.cmbsoft.livecontrol.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import com.jsyn.devices.AudioDeviceManager;
import processing.core.PConstants;
import processing.core.PGraphics;
import processing.sound.Sound;

import static be.cmbsoft.livecontrol.LiveControl.error;

/**
 * Lets the user pick the audio input device: the system default, or one of the devices with input channels, as the
 * Processing Sound library lists them (so the name can later be passed to {@link Sound#inputDevice(String)}). Clicking
 * a device picks it and closes the dialog; the current one is highlighted. When there are more devices than fit, the
 * list scrolls with the mouse wheel (see {@link #mouseWheel(int)}).
 */
public class AudioInputModal extends Modal
{
    private static final int ROW_HEIGHT    = 44;
    private static final int ROW_GAP       = 6;
    private static final int ROW_STEP      = ROW_HEIGHT + ROW_GAP;
    private static final int RADIO_SIZE    = 18;
    private static final int BUTTON_WIDTH  = 160;
    private static final int BUTTON_HEIGHT = 44;
    private static final int GAP           = 16;

    private final String           current;
    private final Consumer<String> onSelect;
    // null stands for the system default
    private final List<String>     devices = new ArrayList<>();
    private       String           defaultDevice;
    private       String           problem;
    // The selected device wasn't found
    private       boolean          currentMissing;
    private       int              firstRow;

    /**
     * @param current  the selected device, null for the system default
     * @param onSelect gets the picked device, null for the system default; only called when it's another one
     */
    public AudioInputModal(String current, Consumer<String> onSelect)
    {
        this.current = current;
        this.onSelect = onSelect;
    }

    @Override
    protected void setup()
    {
        devices.add(null);
        try
        {
            AudioDeviceManager manager   = Sound.getAudioDeviceManager();
            int                defaultId = manager.getDefaultInputDeviceID();
            for (int id = 0; id < manager.getDeviceCount(); id++)
            {
                String name = manager.getDeviceName(id);
                if (manager.getMaxInputChannels(id) > 0 && name != null && !devices.contains(name))
                {
                    devices.add(name);
                }
                if (id == defaultId)
                {
                    defaultDevice = name;
                }
            }
        }
        catch (RuntimeException | LinkageError exception)
        {
            error("Could not list the audio devices", new RuntimeException(exception));
            problem = "Could not list the audio devices: " + exception.getMessage();
        }
        // A selected device that isn't there (anymore) still shows, so it's clear what's selected
        if (current != null && !devices.contains(current))
        {
            currentMissing = problem == null;
            devices.add(current);
        }
        setSize(640, TITLE_HEIGHT + 2 * PADDING + devices.size() * ROW_STEP + GAP + BUTTON_HEIGHT + 40);
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        int width   = getContentWidth();
        int height  = getContentHeight();
        int visible = visibleRows();
        firstRow = Math.max(0, Math.min(devices.size() - visible, firstRow));
        boolean scrolls  = devices.size() > visible;
        int     rowWidth = scrolls ? width - 20 : width;

        String  picked = null;
        boolean pick   = false;
        for (int row = 0; row < visible && firstRow + row < devices.size(); row++)
        {
            String  device   = devices.get(firstRow + row);
            float   y        = row * ROW_STEP;
            boolean selected = Objects.equals(device, current);
            boolean over     = isMouseOver(0, y, rowWidth, ROW_HEIGHT);
            if (over && isMouseJustPressed() && getMouseButton() == PConstants.LEFT)
            {
                picked = device;
                pick = true;
            }
            drawRow(g, state, device, selected, over, y, rowWidth);
        }
        if (scrolls)
        {
            drawScrollIndicator(g, width, visible);
        }

        if (problem != null)
        {
            g.fill(220, 120, 80);
            g.textFont(state.getFont(16));
            g.textAlign(PConstants.LEFT, PConstants.BOTTOM);
            g.text(problem, 0, height - BUTTON_HEIGHT - GAP / 2f);
        }

        if (button(g, state, "Cancel", width - BUTTON_WIDTH, height - BUTTON_HEIGHT, BUTTON_WIDTH, BUTTON_HEIGHT,
            true))
        {
            close();
        }
        else if (pick)
        {
            close();
            boolean changed = !Objects.equals(picked, current);
            if (changed)
            {
                onSelect.accept(picked);
            }
        }
    }

    @Override
    protected String getTitle()
    {
        return "Audio input";
    }

    private void drawRow(PGraphics g, ProgramState state, String device, boolean selected, boolean over, float y,
        int width)
    {
        g.stroke(selected ? accentColour : borderColour);
        g.strokeWeight(selected ? 3 : 1);
        g.fill(over ? mouseOverColour : buttonColour);
        g.rect(0, y, width, ROW_HEIGHT, 6);

        // Radio button
        float centreY = y + ROW_HEIGHT / 2f;
        float radioX  = 14 + RADIO_SIZE / 2f;
        g.strokeWeight(2);
        g.stroke(selected ? accentColour : fontColour);
        g.noFill();
        g.ellipse(radioX, centreY, RADIO_SIZE, RADIO_SIZE);
        if (selected)
        {
            g.noStroke();
            g.fill(accentColour);
            g.ellipse(radioX, centreY, RADIO_SIZE / 2f, RADIO_SIZE / 2f);
        }

        String label = device == null
            ? "System default" + (defaultDevice == null ? "" : " (" + defaultDevice + ")")
            : device;
        boolean missing = currentMissing && selected;
        g.fill(fontColour);
        g.textFont(state.getFont(20));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        float textX = radioX + RADIO_SIZE / 2f + 14;
        float right = width - 14;
        if (missing)
        {
            g.fill(220, 120, 80);
            g.textFont(state.getFont(16));
            g.textAlign(PConstants.RIGHT, PConstants.CENTER);
            g.text("not connected", right, centreY - 2);
            right -= g.textWidth("not connected") + 14;
            g.fill(fontColour);
            g.textFont(state.getFont(20));
            g.textAlign(PConstants.LEFT, PConstants.CENTER);
        }
        g.text(fit(g, label, right - textX), textX, centreY - 2);
    }

    private void drawScrollIndicator(PGraphics g, int width, int visible)
    {
        float trackHeight = visible * ROW_STEP - ROW_GAP;
        float thumbHeight = Math.max(30, trackHeight * visible / devices.size());
        float travel      = trackHeight - thumbHeight;
        float thumbY      = travel * firstRow / Math.max(1, devices.size() - visible);
        g.noStroke();
        g.fill(buttonColour);
        g.rect(width - 10, 0, 10, trackHeight, 3);
        g.fill(borderColour);
        g.rect(width - 10, thumbY, 10, thumbHeight, 3);
    }

    /**
     * Cuts text off with "..." so it fits in a width, in the current font.
     */
    private static String fit(PGraphics g, String text, float width)
    {
        if (g.textWidth(text) <= width)
        {
            return text;
        }
        int length = text.length();
        while (length > 0 && g.textWidth(text.substring(0, length) + "...") > width)
        {
            length--;
        }
        return text.substring(0, length) + "...";
    }

    /**
     * Scrolls the list a row per notch, when it doesn't fit.
     *
     * @param count the amount the wheel turned, positive is down
     */
    public void mouseWheel(int count)
    {
        firstRow = Math.max(0, Math.min(devices.size() - visibleRows(), firstRow + count));
    }

    private int visibleRows()
    {
        int listHeight = getContentHeight() - BUTTON_HEIGHT - GAP;
        return Math.max(1, (listHeight + ROW_GAP) / ROW_STEP);
    }

}
