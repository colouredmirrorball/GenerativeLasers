package be.cmbsoft.livecontrol.ui;

import java.util.List;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.midi.MidiDeviceContainer;
import cmbsoft.cgui.widgets.Scrollbar;
import processing.core.PConstants;

/**
 * The MIDI device selection on the settings tab, right of the matrix size: a list of the MIDI inputs and one of the
 * MIDI outputs, where any number of each can be selected by clicking them, and a refresh button that looks up the
 * devices again (for devices plugged in after starting). Selections are saved in the settings and apply right away.
 * <p>
 * Draws itself and handles its own mouse input; call {@link #draw()} every frame the settings tab is shown.
 */
public class MidiDevicesPanel
{
    private static final int LEFT           = 760;
    private static final int RIGHT_MARGIN   = 40;
    private static final int COLUMN_GAP     = 40;
    private static final int MAX_COLUMN     = 440;
    private static final int MIN_COLUMN     = 220;
    private static final int TITLE_Y        = UIBuilder.SETTINGS_TOP - 70; // like "Matrix size"
    private static final int REFRESH_WIDTH  = 140;
    private static final int REFRESH_HEIGHT = 48;
    private static final int COLUMN_LABEL_Y = UIBuilder.SETTINGS_TOP - 10;
    private static final int LIST_TOP       = UIBuilder.SETTINGS_TOP + 20;
    private static final int BOTTOM_MARGIN  = 20;
    private static final int ROW_HEIGHT     = 50;
    private static final int ROW_GAP        = 8;
    private static final int ROW_STEP       = ROW_HEIGHT + ROW_GAP;
    private static final int CHECK_SIZE     = 24;
    private static final int PADDING        = 13;

    private final LiveControl         parent;
    private final MidiDeviceContainer midi;
    private final Column              inputs;
    private final Column              outputs;

    public MidiDevicesPanel(LiveControl parent, MidiDeviceContainer midi)
    {
        this.parent = parent;
        this.midi = midi;
        inputs = new Column("Inputs", "No MIDI inputs found", true);
        outputs = new Column("Outputs", "No MIDI outputs found", false);
    }

    /**
     * Scrolls the list under the mouse.
     *
     * @param count the amount the wheel turned, positive is down
     */
    public void mouseWheel(int count)
    {
        inputs.scrollbar.mouseWheel(count);
        outputs.scrollbar.mouseWheel(count);
    }

    public void draw()
    {
        boolean  clicked = parent.isMouseClicked();
        UIConfig config  = parent.getUiConfig();
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(32));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text("MIDI devices", LEFT, TITLE_Y);
        drawRefreshButton(LEFT + parent.textWidth("MIDI devices") + 30, clicked);

        int columnWidth = columnWidth();
        inputs.draw(LEFT, columnWidth, clicked);
        outputs.draw(LEFT + columnWidth + COLUMN_GAP, columnWidth, clicked);
    }

    private void drawRefreshButton(float x, boolean clicked)
    {
        UIConfig config = parent.getUiConfig();
        float    y      = TITLE_Y - REFRESH_HEIGHT / 2f;
        boolean  over   = isInside(parent.mouseX, parent.mouseY, x, y, REFRESH_WIDTH, REFRESH_HEIGHT);
        if (over && clicked)
        {
            midi.refresh();
        }
        parent.strokeWeight(1);
        parent.stroke(over ? config.getMouseOverColor() : config.getForegroundColor());
        parent.fill(config.getIdleColor());
        parent.rect(x, y, REFRESH_WIDTH, REFRESH_HEIGHT, 3);
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(22));
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        parent.text("Refresh", x + REFRESH_WIDTH / 2f, TITLE_Y);
    }

    private int columnWidth()
    {
        int available = parent.width - LEFT - RIGHT_MARGIN - COLUMN_GAP;
        return Math.max(MIN_COLUMN, Math.min(MAX_COLUMN, available / 2));
    }

    private static boolean isInside(float px, float py, float x, float y, float w, float h)
    {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    private int listHeight()
    {
        return Math.max(ROW_HEIGHT, parent.height - BOTTOM_MARGIN - LIST_TOP);
    }

    /**
     * Why a selected device isn't in use, or null when it is (or isn't selected).
     */
    private String status(String name, boolean input)
    {
        boolean selected  = input ? midi.isInputSelected(name) : midi.isOutputSelected(name);
        boolean available = input ? midi.isInputAvailable(name) : midi.isOutputAvailable(name);
        boolean open      = input ? midi.isInputOpen(name) : midi.isOutputOpen(name);
        if (!selected || open)
        {
            return null;
        }
        // Not there: unplugged, or renamed. There but not open: e.g. in use by another program.
        return available ? "could not open" : "not connected";
    }

    /**
     * Cuts text off with "..." so it fits in a width, in the current font.
     */
    private String fit(String text, float width)
    {
        if (parent.textWidth(text) <= width)
        {
            return text;
        }
        String ellipsis = "...";
        int    length   = text.length();
        while (length > 0 && parent.textWidth(text.substring(0, length) + ellipsis) > width)
        {
            length--;
        }
        return text.substring(0, length) + ellipsis;
    }

    /**
     * One of the two lists, with its own scrollbar.
     */
    private class Column
    {
        private final String    title;
        private final String    emptyText;
        private final boolean   input;
        private final Scrollbar scrollbar;

        Column(String title, String emptyText, boolean input)
        {
            this.title = title;
            this.emptyText = emptyText;
            this.input = input;
            scrollbar = new Scrollbar(parent).setWheelStep(ROW_STEP / 2f);
        }

        void draw(int x, int width, boolean clicked)
        {
            UIConfig config = parent.getUiConfig();
            parent.fill(config.getFontColor());
            parent.textFont(parent.getFont(24));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            parent.text(title, x, COLUMN_LABEL_Y);

            List<String> names  = input ? midi.getInputNames() : midi.getOutputNames();
            int          height = listHeight();
            scrollbar.setViewport(x, LIST_TOP, width, height)
                     .setContentLength(Math.max(0, names.size() * ROW_STEP - ROW_GAP));
            scrollbar.update();
            if (names.isEmpty())
            {
                parent.fill(config.getFontColor(), 150);
                parent.textFont(parent.getFont(18));
                parent.textAlign(PConstants.LEFT, PConstants.TOP);
                parent.text(emptyText, x, LIST_TOP);
                return;
            }

            int     rowWidth = (int) scrollbar.getContentWidth();
            float   mouseX   = parent.mouseX;
            float   mouseY   = parent.mouseY;
            boolean overList = scrollbar.isOver(mouseX, mouseY) && !scrollbar.isDragging();
            // Only act after drawing, so the list doesn't change halfway through
            String toggle = null;
            parent.clip(x, LIST_TOP, width, height);
            for (int index = 0; index < names.size(); index++)
            {
                float rowY = LIST_TOP + index * ROW_STEP - scrollbar.getOffset();
                if (rowY + ROW_HEIGHT < LIST_TOP || rowY >= LIST_TOP + height)
                {
                    continue;
                }
                String  name     = names.get(index);
                boolean selected = input ? midi.isInputSelected(name) : midi.isOutputSelected(name);
                boolean over     = overList && isInside(mouseX, mouseY, x, rowY, rowWidth, ROW_HEIGHT);
                if (over && clicked)
                {
                    toggle = name;
                }
                drawRow(name, selected, over, x, rowY, rowWidth);
            }
            parent.noClip();
            scrollbar.display(parent.g);

            if (toggle != null)
            {
                if (input)
                {
                    midi.setInputSelected(toggle, !midi.isInputSelected(toggle));
                }
                else
                {
                    midi.setOutputSelected(toggle, !midi.isOutputSelected(toggle));
                }
                parent.markSettingsChanged();
            }
        }

        private void drawRow(String name, boolean selected, boolean over, int x, float y, int width)
        {
            UIConfig config  = parent.getUiConfig();
            float    centreY = y + ROW_HEIGHT / 2f;
            // Like a toggle: highlighted while selected
            parent.strokeWeight(selected ? 3 : 1);
            parent.stroke(over ? config.getMouseOverColor()
                : selected ? config.getActiveColor() : config.getForegroundColor());
            parent.fill(selected ? config.getForegroundColor() : config.getIdleColor());
            parent.rect(x, y, width, ROW_HEIGHT, 3);

            // Check box
            float checkX = x + PADDING;
            float checkY = centreY - CHECK_SIZE / 2f;
            parent.strokeWeight(2);
            parent.stroke(selected ? config.getActiveColor() : config.getMouseOverColor());
            parent.fill(config.getIdleColor());
            parent.rect(checkX, checkY, CHECK_SIZE, CHECK_SIZE, 3);
            if (selected)
            {
                parent.strokeWeight(3);
                parent.stroke(config.getFontColor());
                parent.line(checkX + 5, centreY, checkX + 10, checkY + CHECK_SIZE - 6);
                parent.line(checkX + 10, checkY + CHECK_SIZE - 6, checkX + CHECK_SIZE - 4, checkY + 5);
            }

            float  textX  = checkX + CHECK_SIZE + PADDING;
            float  right  = x + width - PADDING;
            String status = status(name, input);
            if (status != null)
            {
                parent.fill(220, 120, 80);
                parent.textFont(parent.getFont(16));
                parent.textAlign(PConstants.RIGHT, PConstants.CENTER);
                parent.text(status, right, centreY);
                right -= parent.textWidth(status) + PADDING;
            }
            parent.fill(config.getFontColor());
            parent.textFont(parent.getFont(22));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            parent.text(fit(name, right - textX), textX, centreY);
        }

    }

}
