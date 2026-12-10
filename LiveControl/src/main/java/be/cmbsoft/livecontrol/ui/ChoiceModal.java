package be.cmbsoft.livecontrol.ui;

import java.util.List;
import java.util.function.Consumer;

import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * Asks the user to pick one of a few options: a message, a button per option and Cancel. Picking an option closes it
 * and passes the option's value on; closing it any other way picks nothing.
 *
 * @param <T> the type of the values, which may be null
 */
public class ChoiceModal<T> extends Modal
{
    private static final int OPTION_HEIGHT = 44;
    private static final int OPTION_GAP    = 8;
    private static final int MESSAGE_SPACE = 90;
    private static final int BUTTON_WIDTH  = 160;
    private static final int MAX_OPTIONS   = 10;

    private final String          title;
    private final String          message;
    private final List<Option<T>> options;
    private final Consumer<T>     onChoose;

    public ChoiceModal(String title, String message, List<Option<T>> options, Consumer<T> onChoose)
    {
        this.title = title;
        this.message = message;
        // More would run off the dialog; there are never that many devices in practice
        this.options = options.size() > MAX_OPTIONS ? options.subList(0, MAX_OPTIONS) : options;
        this.onChoose = onChoose;
    }

    @Override
    protected void setup()
    {
        setSize(640, 200 + MESSAGE_SPACE + options.size() * (OPTION_HEIGHT + OPTION_GAP) + OPTION_HEIGHT);
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        int width = getContentWidth();
        g.fill(fontColour);
        g.textFont(state.getFont(20));
        g.textAlign(PConstants.LEFT, PConstants.TOP);
        g.text(message, 0, 0, width, MESSAGE_SPACE);

        float y = MESSAGE_SPACE;
        for (Option<T> option : options)
        {
            if (button(g, state, option.label(), 0, y, width, OPTION_HEIGHT, true))
            {
                close();
                onChoose.accept(option.value());
                return;
            }
            y += OPTION_HEIGHT + OPTION_GAP;
        }
        if (button(g, state, "Cancel", width - BUTTON_WIDTH, getContentHeight() - OPTION_HEIGHT, BUTTON_WIDTH,
            OPTION_HEIGHT, true))
        {
            close();
        }
    }

    @Override
    protected String getTitle()
    {
        return title;
    }

    public record Option<T>(String label, T value) {}

}
