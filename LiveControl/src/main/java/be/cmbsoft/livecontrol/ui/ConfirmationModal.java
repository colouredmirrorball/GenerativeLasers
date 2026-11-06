package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * Asks the user to confirm something before it happens: a message, a Cancel button and a confirm button. Closing it
 * any other way (the close button, clicking outside, ESC) counts as cancelling.
 */
public class ConfirmationModal extends Modal
{
    private static final int BUTTON_WIDTH  = 160;
    private static final int BUTTON_HEIGHT = 44;
    private static final int GAP           = 16;

    private final String   title;
    private final String   message;
    private final String   confirmLabel;
    private final Runnable onConfirm;

    public ConfirmationModal(String title, String message, String confirmLabel, Runnable onConfirm)
    {
        this.title = title;
        this.message = message;
        this.confirmLabel = confirmLabel;
        this.onConfirm = onConfirm;
    }

    @Override
    protected void setup()
    {
        // Taller for longer messages; the text also wraps, so leave some room for that
        int lines = message.split("\n").length;
        setSize(640, Math.min(720, 300 + 28 * lines));
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        int width  = getContentWidth();
        int height = getContentHeight();

        // Wrapped within the content area, above the buttons
        g.fill(fontColour);
        g.textFont(state.getFont(20));
        g.textAlign(PConstants.LEFT, PConstants.TOP);
        g.text(message, 0, 0, width, height - BUTTON_HEIGHT - GAP);

        float buttonY = height - BUTTON_HEIGHT;
        if (button(g, state, "Cancel", width - 2 * BUTTON_WIDTH - GAP, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            close();
        }
        if (button(g, state, confirmLabel, width - BUTTON_WIDTH, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            close();
            onConfirm.run();
        }
    }

    @Override
    protected String getTitle()
    {
        return title;
    }

}
