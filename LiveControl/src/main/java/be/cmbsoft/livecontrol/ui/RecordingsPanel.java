package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.MatrixRecorder;
import be.cmbsoft.livecontrol.actions.DeleteRecordingAction;
import cmbsoft.cgui.widgets.Scrollbar;
import processing.core.PConstants;
import processing.core.PImage;

/**
 * The record button and the list of recordings (see {@link MatrixRecorder}), on the right of the play tab, below the
 * flash mode toggle. Every recording has a row that plays it back or stops it when clicked, and a button to delete it.
 * When the rows don't fit, the list scrolls: with the mouse wheel, or by dragging the scrollbar that appears.
 * <p>
 * Draws itself and handles its own mouse input; call {@link #draw()} every frame the play tab is shown.
 */
public class RecordingsPanel
{
    public static final  int X_FROM_RIGHT  = 300; // left edge, from the right edge of the window
    private static final int WIDTH         = 276;
    // Below the BPM panel and its hint line
    private static final int TOP = BeatPanel.BOTTOM + 44;
    private static final int BOTTOM_MARGIN = 20;
    private static final int RECORD_SIZE   = 56;
    private static final int LIST_GAP      = 16;  // record button to the first row
    private static final int ROW_HEIGHT    = 56;
    private static final int ROW_GAP       = 8;
    private static final int ROW_STEP      = ROW_HEIGHT + ROW_GAP;
    private static final int DELETE_SIZE   = 40;

    private final LiveControl    parent;
    private final MatrixRecorder recorder;
    private final PImage         deleteIcon;
    private final Scrollbar      scrollbar;

    public RecordingsPanel(LiveControl parent)
    {
        this.parent = parent;
        this.recorder = parent.getMatrixRecorder();
        deleteIcon = parent.getIcon("delete", DELETE_SIZE, DELETE_SIZE);
        scrollbar = new Scrollbar(parent).setWheelStep(ROW_STEP / 2f);
    }

    /**
     * Scrolls the list when the mouse is over it.
     *
     * @param count the amount the wheel turned, positive is down
     */
    public void mouseWheel(int count)
    {
        scrollbar.mouseWheel(count);
    }

    public void draw()
    {
        int     count   = recorder.getRecordingCount();
        float   mouseX  = parent.mouseX;
        float   mouseY  = parent.mouseY;
        boolean clicked = parent.isMouseClicked();
        scrollbar.setViewport(x(), listTop(), WIDTH, listHeight()).setContentLength(contentHeight(count));
        scrollbar.update();

        drawRecordButton(mouseX, mouseY, clicked);
        drawRows(count, (int) scrollbar.getContentWidth(), mouseX, mouseY, clicked && !scrollbar.isDragging());
        scrollbar.display(parent.g);
    }

    private int x()
    {
        return parent.width - X_FROM_RIGHT;
    }

    private int listTop()
    {
        return TOP + RECORD_SIZE + LIST_GAP;
    }

    private int listHeight()
    {
        return Math.max(ROW_HEIGHT, parent.height - BOTTOM_MARGIN - listTop());
    }

    private int contentHeight(int count)
    {
        return Math.max(0, count * ROW_STEP - ROW_GAP);
    }

    private void drawRecordButton(float mouseX, float mouseY, boolean clicked)
    {
        UIConfig config    = parent.getUiConfig();
        int      x         = x();
        boolean  recording = recorder.isRecording();
        boolean  over      = isInside(mouseX, mouseY, x, TOP, RECORD_SIZE, RECORD_SIZE);
        if (over && clicked)
        {
            if (recording)
            {
                parent.stopRecording();
            }
            else
            {
                recorder.startRecording();
            }
            recording = recorder.isRecording();
        }

        parent.strokeWeight(recording ? 3 : 1);
        parent.stroke(over ? config.getMouseOverColor() : config.getForegroundColor());
        parent.fill(config.getIdleColor());
        parent.rect(x, TOP, RECORD_SIZE, RECORD_SIZE, 3);
        // Red circle: ready to record. Red square: recording, click to stop.
        parent.noStroke();
        parent.fill(220, 30, 30);
        float centreX = x + RECORD_SIZE / 2f;
        float centreY = TOP + RECORD_SIZE / 2f;
        if (recording)
        {
            parent.rectMode(PConstants.CENTER);
            parent.rect(centreX, centreY, RECORD_SIZE * 0.45f, RECORD_SIZE * 0.45f, 2);
            parent.rectMode(PConstants.CORNER);
        }
        else
        {
            parent.ellipse(centreX, centreY, RECORD_SIZE * 0.55f, RECORD_SIZE * 0.55f);
        }

        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(24));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text(recording ? "Recording..." : "Recordings", x + RECORD_SIZE + 14, centreY);
    }

    private void drawRows(int count, int rowWidth, float mouseX, float mouseY, boolean clicked)
    {
        UIConfig config = parent.getUiConfig();
        int      x      = x();
        int      top    = listTop();
        int      height = listHeight();
        if (count == 0)
        {
            parent.fill(config.getFontColor(), 150);
            parent.textFont(parent.getFont(16));
            parent.textAlign(PConstants.LEFT, PConstants.TOP);
            parent.text("Press record, change the matrix, then press stop to play it back.", x, top, WIDTH, 100);
            return;
        }

        boolean overList = scrollbar.isOver(mouseX, mouseY);
        // Only act after drawing, so the list doesn't change halfway through
        int playToggle = -1;
        int delete     = -1;
        parent.clip(x, top, WIDTH, height);
        float scrollOffset = scrollbar.getOffset();
        int   first        = Math.max(0, (int) (scrollOffset / ROW_STEP));
        for (int index = first; index < count; index++)
        {
            float rowY = top + index * ROW_STEP - scrollOffset;
            if (rowY >= top + height)
            {
                break;
            }
            boolean playing    = recorder.isPlaying(index);
            boolean overRow    = overList && isInside(mouseX, mouseY, x, rowY, rowWidth, ROW_HEIGHT);
            float   deleteX    = x + rowWidth - DELETE_SIZE - (ROW_HEIGHT - DELETE_SIZE) / 2f;
            float   deleteY    = rowY + (ROW_HEIGHT - DELETE_SIZE) / 2f;
            boolean overDelete = overRow && isInside(mouseX, mouseY, deleteX, deleteY, DELETE_SIZE, DELETE_SIZE);
            if (overRow && clicked)
            {
                if (overDelete)
                {
                    delete = index;
                }
                else
                {
                    playToggle = index;
                }
            }

            // Like a toggle: highlighted while playing
            parent.strokeWeight(playing ? 3 : 1);
            parent.stroke(overRow && !overDelete ? config.getMouseOverColor()
                : playing ? config.getActiveColor() : config.getForegroundColor());
            parent.fill(playing ? config.getForegroundColor() : config.getIdleColor());
            parent.rect(x, rowY, rowWidth, ROW_HEIGHT, 3);
            parent.fill(playing ? config.getActiveColor() : config.getForegroundColor());
            parent.textFont(parent.getFont(24));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            parent.text(recorder.getRecordingName(index), x + 14, rowY + ROW_HEIGHT / 2f);

            if (overDelete)
            {
                parent.strokeWeight(1);
                parent.stroke(config.getMouseOverColor());
                parent.noFill();
                parent.rect(deleteX, deleteY, DELETE_SIZE, DELETE_SIZE, 3);
            }
            parent.image(deleteIcon, deleteX, deleteY);
        }
        parent.noClip();

        if (delete >= 0)
        {
            parent.doAction(new DeleteRecordingAction(parent, delete));
        }
        else if (playToggle >= 0)
        {
            if (recorder.isPlaying(playToggle))
            {
                recorder.stop(playToggle);
            }
            else
            {
                recorder.play(playToggle, parent.millis());
            }
        }
    }

    private static boolean isInside(float px, float py, float x, float y, float w, float h)
    {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

}
