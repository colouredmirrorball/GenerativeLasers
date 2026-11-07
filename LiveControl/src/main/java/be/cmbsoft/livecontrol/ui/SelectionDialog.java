package be.cmbsoft.livecontrol.ui;

import java.util.List;

import be.cmbsoft.livecontrol.LiveControl;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GUIContainer;
import cmbsoft.cgui.widgets.PositionCalculator;
import processing.core.PConstants;
import processing.core.PGraphics;
import processing.core.PVector;

/**
 * A draggable modal dialog that shows a row of options as icons, with the current one highlighted, and a Cancel
 * button. Picking an option other than the current one calls {@link #onSelect}. Subclasses can add their own buttons
 * to {@link #gui}, placed with {@link #relative} and {@link #buttonY}.
 */
public abstract class SelectionDialog<T extends SelectionOption>
{

    protected static final int         ICON_SIZE     = 96;
    protected static final int         CELL_WIDTH    = 150;
    protected static final int         PADDING       = 32;
    protected static final int         TITLE_HEIGHT  = 64;
    protected static final int         LABEL_HEIGHT  = 40;
    protected static final int         BUTTON_WIDTH  = 200;
    protected static final int         BUTTON_HEIGHT = 56;
    protected static final int         BUTTON_GAP    = 24;
    protected final        LiveControl parent;
    protected final        GUI         gui;
    private final          List<T>     options;
    private                boolean     open          = false;
    private                T           current;
    // Where the user dragged the panel to, as an offset from the centred position. Kept between
    // openings so the dialog comes back where it was left.
    private                float       offsetX;
    private                float       offsetY;
    private                boolean     dragging;
    private                float       grabX;
    private                float       grabY;
    private                boolean     wasMousePressed;
    private                boolean     pressStartedOutside;
    protected SelectionDialog(LiveControl parent, List<T> options)
    {
        this.parent = parent;
        this.gui = new GUI(parent);
        this.options = List.copyOf(options);

        for (int i = 0; i < this.options.size(); i++)
        {
            T   option = this.options.get(i);
            int index  = i;
            gui.addMultipleImagesButton(getClass().getSimpleName() + " " + option.getLabel(),
                   parent.getIcon(option.getIcon(), ICON_SIZE, ICON_SIZE))
               .setPosition(relative((x, y) -> new PVector(
                   x + PADDING + index * CELL_WIDTH + (CELL_WIDTH - ICON_SIZE) / 2f,
                   y + PADDING + TITLE_HEIGHT)))
               .setInfoText(option.getLabel())
               .setPressAction(() -> select(option));
        }

        gui.addButton("Cancel")
           .setPosition(relative(
               (x, y) -> new PVector(x + panelWidth() - PADDING - BUTTON_WIDTH, buttonY(y))))
           .setSize(BUTTON_WIDTH, BUTTON_HEIGHT)
           .setFontSize(28)
           .setPressAction(this::close);
    }

    /**
     * Position relative to the panel's top left corner, recalculated every frame so it follows
     * window resizes.
     */
    protected PositionCalculator relative(PanelOffset offset)
    {
        return new PositionCalculator()
        {
            @Override
            public PVector updatePosition(GUIContainer container, int width, int height)
            {
                return offset.at(panelX(), panelY());
            }
        };
    }

    private void select(T option)
    {
        close();
        if (option != current)
        {
            onSelect(option);
        }
    }

    protected int panelWidth()
    {
        return 2 * PADDING + options.size() * CELL_WIDTH;
    }

    protected float buttonY(float panelY)
    {
        return panelY + panelHeight() - PADDING - BUTTON_HEIGHT;
    }

    public void close()
    {
        open = false;
        dragging = false;
    }

    /**
     * The dragged position, kept inside the window (also after it's resized).
     */
    private int panelX()
    {
        return clampToWindow(centredX() + offsetX, parent.width - panelWidth());
    }

    private int panelY()
    {
        return clampToWindow(centredY() + offsetY, parent.height - panelHeight());
    }

    /**
     * Called (after the dialog closed) when the user picked an option other than the current one.
     */
    protected abstract void onSelect(T option);

    private int panelHeight()
    {
        return PADDING + TITLE_HEIGHT + ICON_SIZE + LABEL_HEIGHT + BUTTON_GAP + BUTTON_HEIGHT
            + PADDING;
    }

    private static int clampToWindow(float position, int max)
    {
        return Math.round(Math.max(0, Math.min(position, Math.max(0, max))));
    }

    private int centredX()
    {
        return (parent.width - panelWidth()) / 2;
    }

    private int centredY()
    {
        return (parent.height - panelHeight()) / 2;
    }

    /**
     * The text at the top of the panel.
     */
    protected abstract String title();

    /**
     * Opens the dialog with the given option highlighted (may be null).
     */
    protected void openWith(T current)
    {
        this.current = current;
        // The press that opened the dialog doesn't count as a drag or as a click outside
        wasMousePressed = parent.isMousePressed();
        pressStartedOutside = false;
        dragging = false;
        open = true;
    }

    public boolean isOpen()
    {
        return open;
    }

    /**
     * Draws the dialog and processes its input. Call this last in the draw loop, so it ends up on
     * top.
     */
    public void draw(PGraphics g)
    {
        if (!open)
        {
            return;
        }
        handleDrag();
        UIConfig config = parent.getUiConfig();
        int      x      = panelX();
        int      y      = panelY();

        // The sketch runs in P3D with depth testing on, which lets things drawn earlier show
        // through the dialog. Draw the dialog without the depth test so it always ends up on top.
        g.hint(PConstants.DISABLE_DEPTH_TEST);
        g.pushStyle();
        // Dim everything underneath
        g.noStroke();
        g.fill(0, 170);
        g.rect(0, 0, parent.width, parent.height);

        // Panel
        g.fill(config.getBackgroundColor());
        g.stroke(config.getForegroundColor());
        g.strokeWeight(2);
        g.rect(x, y, panelWidth(), panelHeight(), 8);

        // Title
        g.fill(config.getFontColor());
        g.textFont(parent.getFont(32));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(title(), x + PADDING, y + PADDING + TITLE_HEIGHT / 2f - 8);

        // Highlight the current option and label every icon
        g.textFont(parent.getFont(20));
        g.textAlign(PConstants.CENTER, PConstants.TOP);
        int iconY = y + PADDING + TITLE_HEIGHT;
        for (int i = 0; i < options.size(); i++)
        {
            int cellX = x + PADDING + i * CELL_WIDTH;
            if (options.get(i) == current)
            {
                g.noFill();
                g.stroke(config.getActiveColor());
                g.strokeWeight(3);
                g.rect(cellX + 8, iconY - 12, CELL_WIDTH - 16, ICON_SIZE + LABEL_HEIGHT + 16, 6);
            }
            g.fill(config.getFontColor());
            g.text(options.get(i).getLabel(), cellX + CELL_WIDTH / 2f, iconY + ICON_SIZE + 8);
        }
        g.popStyle();

        boolean clicked = parent.isMouseClicked();
        gui.update();
        g.hint(PConstants.ENABLE_DEPTH_TEST);
        // A click outside the panel cancels; a click that a button already used to close the dialog is ignored.
        // The press has to start outside too, so releasing a drag outside the panel doesn't close it.
        if (clicked && open && pressStartedOutside
            && !parent.isMouseOver(x, y, x + panelWidth(), y + panelHeight()))
        {
            close();
        }
    }

    /**
     * Moves the panel while the mouse is held down on its title area.
     */
    private void handleDrag()
    {
        boolean pressed = parent.isMousePressed();
        if (pressed && !wasMousePressed)
        {
            int x = panelX();
            int y = panelY();
            pressStartedOutside = !parent.isMouseOver(x, y, x + panelWidth(), y + panelHeight());
            if (parent.isMouseOver(x, y, x + panelWidth(), y + PADDING + TITLE_HEIGHT))
            {
                dragging = true;
                grabX = parent.mouseX - x;
                grabY = parent.mouseY - y;
            }
        }
        if (!pressed)
        {
            dragging = false;
        }
        wasMousePressed = pressed;

        if (dragging)
        {
            offsetX = parent.mouseX - grabX - centredX();
            offsetY = parent.mouseY - grabY - centredY();
            // Keep the offset inside the window, so dragging back from an edge moves the panel at once
            offsetX = panelX() - centredX();
            offsetY = panelY() - centredY();
        }
    }

    @FunctionalInterface
    protected interface PanelOffset
    {

        PVector at(float panelX, float panelY);

    }

}
