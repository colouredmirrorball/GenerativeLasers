package be.cmbsoft.livecontrol.ui;

import java.util.Arrays;
import java.util.Optional;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.SourceWrapper;
import be.cmbsoft.livecontrol.gui.GUI;
import be.cmbsoft.livecontrol.gui.GUIContainer;
import be.cmbsoft.livecontrol.gui.PositionCalculator;
import be.cmbsoft.livecontrol.sources.AudioEffectsSourceWrapper;
import be.cmbsoft.livecontrol.sources.BeamSourceWrapper;
import be.cmbsoft.livecontrol.sources.EmptySourceWrapper;
import be.cmbsoft.livecontrol.sources.IldaFolderPlayerSourceWrapper;
import be.cmbsoft.livecontrol.sources.OscillabstractSourceWrapper;
import processing.core.PConstants;
import processing.core.PGraphics;
import processing.core.PVector;


public class SourceSelectionDialog {

    public enum SourceType {
        ILDA_FOLDER("ildafolder", "ILDA folder", IldaFolderPlayerSourceWrapper.class),
        AUDIO("audio", "Audio", AudioEffectsSourceWrapper.class),
        BEAMS("beams", "Beams", BeamSourceWrapper.class),
        OSCILLABSTRACT("oscillabstract", "Oscillabstract", OscillabstractSourceWrapper.class),
        EMPTY("empty", "Empty", EmptySourceWrapper.class);

        private final String icon;
        private final String label;
        private final Class<? extends SourceWrapper> wrapperClass;

        SourceType(String icon, String label, Class<? extends SourceWrapper> wrapperClass) {
            this.icon = icon;
            this.label = label;
            this.wrapperClass = wrapperClass;
        }

        public static Optional<SourceType> of(SourceWrapper wrapper) {
            return Arrays.stream(values())
                .filter(type -> type.wrapperClass.isInstance(wrapper))
                .findFirst();
        }

        public String getLabel() {
            return label;
        }
    }

    @FunctionalInterface
    private interface PanelOffset {

        PVector at(float panelX, float panelY);

    }
    private static final int ICON_SIZE = 96;
    private static final int CELL_WIDTH = 150;
    private static final int PADDING = 32;
    private static final int TITLE_HEIGHT = 64;
    private static final int LABEL_HEIGHT = 40;
    private static final int BUTTON_WIDTH = 200;
    private static final int BUTTON_HEIGHT = 56;
    private static final int BUTTON_GAP = 24;
    private final LiveControl parent;
    private final GUI gui;
    private final SourceType[] types = SourceType.values();
    private boolean open = false;
    private int row;
    private SourceType currentType;
    private boolean currentEditable;
    // Where the user dragged the panel to, as an offset from the centred position. Kept between
    // openings so the dialog comes back where it was left.
    private float offsetX;
    private float offsetY;
    private boolean dragging;
    private float grabX;
    private float grabY;
    private boolean wasMousePressed;
    private boolean pressStartedOutside;

    public SourceSelectionDialog(LiveControl parent) {
        this.parent = parent;
        this.gui = new GUI(parent);

        for (int i = 0; i < types.length; i++) {
            SourceType type = types[i];
            int index = i;
            gui.addMultipleImagesButton("Source type " + type.label,
                    parent.getIcon(type.icon, ICON_SIZE, ICON_SIZE))
                .setPosition(relative((x, y) -> new PVector(
                    x + PADDING + index * CELL_WIDTH + (CELL_WIDTH - ICON_SIZE) / 2f,
                    y + PADDING + TITLE_HEIGHT)))
                .setInfoText(type.label)
                .setPressAction(() -> select(type));
        }

        gui.addButton("Edit")
            .setPosition(relative((x, y) -> new PVector(
                x + panelWidth() - PADDING - 2 * BUTTON_WIDTH - BUTTON_GAP, buttonY(y))))
            .setSize(BUTTON_WIDTH, BUTTON_HEIGHT)
            .setFontSize(28)
            .setInfoText("Edit the current source")
            .addVisibility(ignored -> currentEditable)
            .setPressAction(this::editCurrent);

        gui.addButton("Cancel")
            .setPosition(relative(
                (x, y) -> new PVector(x + panelWidth() - PADDING - BUTTON_WIDTH, buttonY(y))))
            .setSize(BUTTON_WIDTH, BUTTON_HEIGHT)
            .setFontSize(28)
            .setPressAction(this::close);
    }

    public void open(int row) {
        this.row = row;
        SourceWrapper current = parent.getLaserMatrix().getSource(row);
        currentType = SourceType.of(current).orElse(null);
        currentEditable = current.isEditable();
        // The press that opened the dialog doesn't count as a drag or as a click outside
        wasMousePressed = parent.isMousePressed();
        pressStartedOutside = false;
        dragging = false;
        open = true;
    }

    public void close() {
        open = false;
        dragging = false;
    }

    public boolean isOpen() {
        return open;
    }

    /**
     * Draws the dialog and processes its input. Call this last in the draw loop, so it ends up on
     * top.
     */
    public void draw(PGraphics g) {
        if (!open) {
            return;
        }
        handleDrag();
        UIConfig config = parent.getUiConfig();
        int x = panelX();
        int y = panelY();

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
        g.text("Select source for row " + (row + 1), x + PADDING,
            y + PADDING + TITLE_HEIGHT / 2f - 8);

        // Highlight the current type and label every icon
        g.textFont(parent.getFont(20));
        g.textAlign(PConstants.CENTER, PConstants.TOP);
        int iconY = y + PADDING + TITLE_HEIGHT;
        for (int i = 0; i < types.length; i++) {
            int cellX = x + PADDING + i * CELL_WIDTH;
            if (types[i] == currentType) {
                g.noFill();
                g.stroke(config.getActiveColor());
                g.strokeWeight(3);
                g.rect(cellX + 8, iconY - 12, CELL_WIDTH - 16, ICON_SIZE + LABEL_HEIGHT + 16, 6);
            }
            g.fill(config.getFontColor());
            g.text(types[i].label, cellX + CELL_WIDTH / 2f, iconY + ICON_SIZE + 8);
        }
        g.popStyle();

        boolean clicked = parent.isMouseClicked();
        gui.update();
        g.hint(PConstants.ENABLE_DEPTH_TEST);
        // A click outside the panel cancels; a click that a button already used to close the dialog is ignored.
        // The press has to start outside too, so releasing a drag outside the panel doesn't close it.
        if (clicked && open && pressStartedOutside
            && !parent.isMouseOver(x, y, x + panelWidth(), y + panelHeight())) {
            close();
        }
    }

    private static int clampToWindow(float position, int max) {
        return Math.round(Math.max(0, Math.min(position, Math.max(0, max))));
    }

    private void select(SourceType type) {
        close();
        if (type != currentType) {
            parent.replaceSource(row, type);
        }
    }

    private void editCurrent() {
        close();
        parent.getLaserMatrix().getSource(row).edit();
    }

    private int panelWidth() {
        return 2 * PADDING + types.length * CELL_WIDTH;
    }

    private int panelHeight() {
        return PADDING + TITLE_HEIGHT + ICON_SIZE + LABEL_HEIGHT + BUTTON_GAP + BUTTON_HEIGHT
            + PADDING;
    }

    /**
     * Moves the panel while the mouse is held down on its title area.
     */
    private void handleDrag() {
        boolean pressed = parent.isMousePressed();
        if (pressed && !wasMousePressed) {
            int x = panelX();
            int y = panelY();
            pressStartedOutside = !parent.isMouseOver(x, y, x + panelWidth(), y + panelHeight());
            if (parent.isMouseOver(x, y, x + panelWidth(), y + PADDING + TITLE_HEIGHT)) {
                dragging = true;
                grabX = parent.mouseX - x;
                grabY = parent.mouseY - y;
            }
        }
        if (!pressed) {
            dragging = false;
        }
        wasMousePressed = pressed;

        if (dragging) {
            offsetX = parent.mouseX - grabX - centredX();
            offsetY = parent.mouseY - grabY - centredY();
            // Keep the offset inside the window, so dragging back from an edge moves the panel at once
            offsetX = panelX() - centredX();
            offsetY = panelY() - centredY();
        }
    }

    private int centredX() {
        return (parent.width - panelWidth()) / 2;
    }

    private int centredY() {
        return (parent.height - panelHeight()) / 2;
    }

    /**
     * The dragged position, kept inside the window (also after it's resized).
     */
    private int panelX() {
        return clampToWindow(centredX() + offsetX, parent.width - panelWidth());
    }

    private int panelY() {
        return clampToWindow(centredY() + offsetY, parent.height - panelHeight());
    }

    private float buttonY(float panelY) {
        return panelY + panelHeight() - PADDING - BUTTON_HEIGHT;
    }

    /**
     * Position relative to the panel's top left corner, recalculated every frame so it follows
     * window resizes.
     */
    private PositionCalculator relative(PanelOffset offset) {
        return new PositionCalculator() {
            @Override
            public PVector updatePosition(GUIContainer container, int width, int height) {
                return offset.at(panelX(), panelY());
            }
        };
    }

}
