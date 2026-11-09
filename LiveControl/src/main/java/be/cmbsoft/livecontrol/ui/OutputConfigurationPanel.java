package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.laseroutput.Bounds;
import be.cmbsoft.laseroutput.LaserOutput;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.OutputManager;
import cmbsoft.cgui.actions.SliderValueUpdatedAction;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GuiSlider;
import processing.core.PConstants;
import processing.core.PVector;

/**
 * The settings of the output that was selected with its "Configure" toggle in the {@link OutputAssignmentUI}, right of
 * the output slots: its intensity and its geometric correction. Call {@link #draw()} every frame the tab is shown.
 */
public class OutputConfigurationPanel
{
    private static final int X             = OutputAssignmentUI.RIGHT_EDGE + 40;
    private static final int TITLE_Y       = OutputAssignmentUI.HEADER_Y;
    private static final int LABEL_WIDTH   = 110;
    private static final int INTENSITY_Y   = OutputAssignmentUI.TOP;
    private static final int SLIDER_HEIGHT = 32;
    private static final int SLIDER_WIDTH  = 360;
    private static final int GEOMETRY_Y    = INTENSITY_Y + SLIDER_HEIGHT + 30;
    private static final int EDITOR_Y      = GEOMETRY_Y + 34;
    private static final int MIN_EDITOR    = 200;

    private final LiveControl        parent;
    private final OutputManager      outputManager;
    private final OutputAssignmentUI assignmentUI;
    private final GuiSlider          intensitySlider;

    public OutputConfigurationPanel(GUI gui, LiveControl parent, OutputManager outputManager,
        OutputAssignmentUI assignmentUI, int groupIndex)
    {
        this.parent = parent;
        this.outputManager = outputManager;
        this.assignmentUI = assignmentUI;

        intensitySlider = gui.addSlider()
                             .setBounds(0, 1)
                             .setValueChangedAction(new SliderValueUpdatedAction()
                             {
                                 @Override
                                 public void execute(GuiSlider slider)
                                 {
                                     outputManager.setIntensity(assignmentUI.getSelectedOutput(),
                                         slider.getPosition());
                                 }

                                 @Override
                                 public void undo(GuiSlider slider)
                                 {
                                     // Not on the undo stack
                                 }
                             })
                             .setPosition(X + LABEL_WIDTH, INTENSITY_Y)
                             .setSize(SLIDER_WIDTH, SLIDER_HEIGHT)
                             .setFillcolour(parent.getUiConfig().getActiveColor())
                             .setInfoText("Master intensity of the output")
                             .addVisibility(ignored -> selectedOutput() != null)
                             .setGroupIndex(groupIndex);
        intensitySlider.setTitle(null);
    }

    private LaserOutputWrapper selectedOutput()
    {
        return outputManager.getOutput(assignmentUI.getSelectedOutput());
    }

    public void draw()
    {
        UIConfig           config  = parent.getUiConfig();
        String             id      = assignmentUI.getSelectedOutput();
        LaserOutputWrapper wrapper = selectedOutput();
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(24));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        if (wrapper == null)
        {
            parent.text("Configure output", X, TITLE_Y);
            parent.fill(config.getFontColor(), 150);
            parent.textFont(parent.getFont(18));
            parent.text("Switch on \"Configure\" on an output to change its settings here.", X, INTENSITY_Y,
                Math.max(MIN_EDITOR, parent.width - X - 20), 100);
            return;
        }
        int    slot  = outputManager.getSlotOf(id);
        String where = slot >= 0 ? "Output " + (slot + 1) : "not in a slot";
        parent.text(outputManager.getLabel(id) + " (" + where + ")", X, TITLE_Y);

        // Follow the output, unless the slider is the one changing it
        if (!intensitySlider.isDragging())
        {
            intensitySlider.setPosition(outputManager.getIntensity(id));
        }
        parent.textFont(parent.getFont(18));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text("Intensity", X, INTENSITY_Y + SLIDER_HEIGHT / 2f);
        parent.text(Math.round(outputManager.getIntensity(id) * 100) + " %",
            X + LABEL_WIDTH + SLIDER_WIDTH + 20, INTENSITY_Y + SLIDER_HEIGHT / 2f);

        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Geometric correction", X, GEOMETRY_Y);
        int size = Math.max(MIN_EDITOR, Math.min(parent.width - X - 20, parent.height - EDITOR_Y - 50));
        drawBoundsEditor(wrapper.getWrappedOutput(), X, EDITOR_Y, size, size);
    }

    /**
     * The quadrilateral an output projects in. Pressing the mouse in one of the quarters of the editor moves that
     * corner.
     */
    private void drawBoundsEditor(LaserOutput output, int x, int y, int w, int h)
    {
        Bounds bounds = output.getBounds();
        if (parent.mousePressed && !assignmentUI.isDragging() && !intensitySlider.isDragging()
            && parent.isMouseOver(x, y, x + w, y + h))
        {
            PVector mouse = new PVector(LiveControl.map(parent.mouseX, x, x + w, -1, 1),
                LiveControl.map(parent.mouseY, y, y + h, -1, 1));
            boolean left  = parent.mouseX < x + w / 2;
            boolean upper = parent.mouseY < y + h / 2;
            if (left && upper)
            {
                bounds.setUpperLeft(mouse);
            }
            else if (left)
            {
                bounds.setLowerLeft(mouse);
            }
            else if (upper)
            {
                bounds.setUpperRight(mouse);
            }
            else
            {
                bounds.setLowerRight(mouse);
            }
            outputManager.persistBounds(output, bounds);
        }
        parent.stroke(255, 0, 0);
        parent.strokeWeight(3);
        parent.fill(150, 50, 50);
        parent.beginShape(PConstants.QUADS);
        vertex(bounds.getLowerLeft(), x, y, w, h);
        vertex(bounds.getUpperLeft(), x, y, w, h);
        vertex(bounds.getUpperRight(), x, y, w, h);
        vertex(bounds.getLowerRight(), x, y, w, h);
        parent.endShape();
        parent.noFill();
        parent.stroke(parent.getUiConfig().getForegroundColor());
        parent.strokeWeight(1);
        parent.rect(x, y, w, h);

        parent.fill(parent.getUiConfig().getFontColor());
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Points: " + output.getCurrentFramePointCount(), x, y + h + 8);
    }

    private void vertex(PVector corner, int x, int y, int w, int h)
    {
        parent.vertex(LiveControl.map(corner.x, -1, 1, x, x + w), LiveControl.map(corner.y, -1, 1, y, y + h));
    }

}
