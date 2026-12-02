package be.cmbsoft.livecontrol.ui;

import java.util.function.Consumer;

import be.cmbsoft.laseroutput.Bounds;
import be.cmbsoft.laseroutput.LaserOutput;
import be.cmbsoft.laseroutput.OutputOption;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.OutputManager;
import be.cmbsoft.livecontrol.OutputManager.Placement;
import cmbsoft.cgui.actions.SliderValueUpdatedAction;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GuiSlider;
import cmbsoft.cgui.widgets.GuiToggle;
import processing.core.PApplet;
import processing.core.PConstants;
import processing.core.PVector;

/**
 * The settings of the output that was selected with its "Configure" toggle in the {@link OutputAssignmentUI}, right of
 * the output slots: its intensity, whether it's inverted, whether it blanks static dots and its geometric correction.
 * Its optimisation settings open in an {@link OptimisationModal}. Call {@link #draw()} every frame the tab is shown.
 */
public class OutputConfigurationPanel
{
    private static final int X             = OutputAssignmentUI.RIGHT_EDGE + 40;
    private static final int TITLE_Y       = OutputAssignmentUI.HEADER_Y;
    private static final int LABEL_WIDTH   = 110;
    private static final int INTENSITY_Y   = OutputAssignmentUI.TOP;
    private static final int SLIDER_HEIGHT = 32;
    private static final int SLIDER_WIDTH  = 360;
    private static final int ROW_HEIGHT       = 24;
    private static final int ROW_STEP         = ROW_HEIGHT + 8;
    // Etherdream only: scan rate, and how far the stream runs ahead of the laser
    private static final int SCAN_RATE_Y = INTENSITY_Y + SLIDER_HEIGHT + 20;
    private static final int LATENCY_Y        = SCAN_RATE_Y + ROW_STEP;
    private static final int INVERT_Y         = LATENCY_Y + ROW_HEIGHT + 20;
    private static final int PLACEMENT_STEP   = ROW_STEP;
    private static final int MIN_PPS          = 1000;
    private static final int MAX_PPS          = 100000;
    private static final int TOGGLE_WIDTH  = 140;
    private static final int TOGGLE_HEIGHT = 40;
    private static final int SAFETY_Y   = INVERT_Y + TOGGLE_HEIGHT + 20;
    private static final int PLACEMENT_Y      = SAFETY_Y + TOGGLE_HEIGHT + 20;
    private static final int PPS_STEP         = 500;
    private static final int PLACEMENT_HEIGHT = ROW_HEIGHT;
    private static final int GEOMETRY_Y       = PLACEMENT_Y + 4 * PLACEMENT_STEP + 22;
    private static final int LINK_X           = X + LABEL_WIDTH + SLIDER_WIDTH + 90;
    private static final int LINK_WIDTH       = 70;
    private static final int EDITOR_Y      = GEOMETRY_Y + 34;
    private static final int MIN_EDITOR    = 200;
    private static final int   RESET_X      = X + 220;
    private static final int   RESET_WIDTH  = 80;
    private static final int   RESET_HEIGHT = 26;
    // Corner handles: drawn this size, grabbed within this distance of the corner, in pixels
    private static final int   HANDLE_SIZE  = 14;
    private static final int   GRAB_RADIUS  = 14;
    // Smallest turn allowed at every corner (cross product of its edges, in -1..1 units): keeps the shape convex
    // and stops corners from collapsing onto each other or onto an edge
    private static final float MIN_TURN     = 0.05f;
    // Corner indices, clockwise on screen
    private static final int   UPPER_LEFT   = 0;
    private static final int   UPPER_RIGHT  = 1;
    private static final int   LOWER_RIGHT  = 2;
    private static final int   LOWER_LEFT   = 3;

    private final LiveControl        parent;
    private final OutputManager      outputManager;
    private final OutputAssignmentUI assignmentUI;
    private final GuiSlider          intensitySlider;
    private final GuiSlider scanRateSlider;
    private final GuiToggle invertXToggle;
    private final GuiToggle invertYToggle;
    private final GuiToggle blankDotsToggle;
    // Offset X, offset Y, size X and size Y, in the order of OutputManager.Placement
    private final GuiSlider[] placementSliders = new GuiSlider[Placement.values().length];
    private final GuiToggle   linkSizesToggle;
    private final PVector grabOffset    = new PVector();
    // The corner being dragged in the bounds editor, -1 when none, and where in the corner's handle it was grabbed
    private       int     draggedCorner = -1;
    private       boolean wasMousePressed;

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

        scanRateSlider = etherdreamSlider(gui, MIN_PPS, MAX_PPS, SCAN_RATE_Y,
            "Scan rate in points per second. Higher draws more points per frame, but must stay within what the "
                + "scanners can do", value -> outputManager.setPps(assignmentUI.getSelectedOutput(),
                Math.round(value / PPS_STEP) * PPS_STEP), groupIndex);

        invertXToggle = optionToggle(gui, "Invert X", OutputOption.INVERT_X, 0, INVERT_Y, groupIndex);
        invertYToggle = optionToggle(gui, "Invert Y", OutputOption.INVERT_Y, 1, INVERT_Y, groupIndex);
        blankDotsToggle = optionToggle(gui, "Blank dots", OutputOption.BLANK_STATIC_DOTS, 0, SAFETY_Y, groupIndex);
        blankDotsToggle.setInfoText("Blank static dots: spots where too much of the frame is lit in one place");

        // Next to the dot blanking: both are about what the laser gets to draw
        gui.addButton("Optimisation")
           .setPressAction(() -> parent.showModal(
               new OptimisationModal(parent, outputManager, assignmentUI.getSelectedOutput())))
           .setPosition(X + LABEL_WIDTH + TOGGLE_WIDTH + 20, SAFETY_Y)
           .setSize(TOGGLE_WIDTH, TOGGLE_HEIGHT)
           .setFontSize(18)
           .setInfoText("Part ordering, point reduction, interpolation, dwell points and colour shift of this output")
           .addVisibility(ignored -> selectedOutput() != null)
           .setGroupIndex(groupIndex);

        for (Placement placement : Placement.values())
        {
            placementSliders[placement.ordinal()] = placementSlider(gui, placement, groupIndex);
        }

        // Spans the two size sliders, right of their values
        linkSizesToggle = gui.addToggle("Link");
        linkSizesToggle.setEnabledAction(() ->
                       {
                           // Uniform from here on: Y follows X
                           outputManager.setSizesLinked(assignmentUI.getSelectedOutput(), true);
                           followOutput(assignmentUI.getSelectedOutput());
                       })
                       .setDisabledAction(
                           () -> outputManager.setSizesLinked(assignmentUI.getSelectedOutput(), false))
                       .setPosition(LINK_X, PLACEMENT_Y + 2 * PLACEMENT_STEP)
                       .setSize(LINK_WIDTH, 2 * PLACEMENT_STEP - (PLACEMENT_STEP - PLACEMENT_HEIGHT))
                       .setFontSize(16)
                       .setInfoText("Link the X and Y size, to scale uniformly")
                       .addVisibility(ignored -> selectedOutput() != null)
                       .setGroupIndex(groupIndex);

        gui.addButton("Reset")
           .setPressAction(() -> outputManager.resetBounds(assignmentUI.getSelectedOutput()))
           .setPosition(RESET_X, GEOMETRY_Y)
           .setSize(RESET_WIDTH, RESET_HEIGHT)
           .setFontSize(16)
           .setInfoText("Put the corners of the geometric correction back in the corners of the frame")
           .addVisibility(ignored -> selectedOutput() != null)
           .setGroupIndex(groupIndex);
    }

    /**
     * A slider for a setting only Etherdream outputs have; it's hidden for other outputs.
     */
    private GuiSlider etherdreamSlider(GUI gui, float min, float max, int y, String info, Consumer<Float> change,
        int groupIndex)
    {
        GuiSlider slider = gui.addSlider()
                              .setBounds(min, max)
                              .setValueChangedAction(new SliderValueUpdatedAction()
                              {
                                  @Override
                                  public void execute(GuiSlider slider)
                                  {
                                      change.accept(slider.getPosition());
                                  }

                                  @Override
                                  public void undo(GuiSlider slider)
                                  {
                                      // Not on the undo stack
                                  }
                              })
                              .setPosition(X + LABEL_WIDTH, y)
                              .setSize(SLIDER_WIDTH, ROW_HEIGHT)
                              .setFillcolour(parent.getUiConfig().getActiveColor())
                              .setInfoText(info)
                              .addVisibility(
                                  ignored -> outputManager.isEtherdream(assignmentUI.getSelectedOutput()))
                              .setGroupIndex(groupIndex);
        slider.setTitle(null);
        return slider;
    }

    /**
     * A slider that changes one part of the placement of the selected output's image inside its bounds.
     */
    private GuiSlider placementSlider(GUI gui, Placement placement, int groupIndex)
    {
        boolean offset = placement == Placement.OFFSET_X || placement == Placement.OFFSET_Y;
        GuiSlider slider = gui.addSlider()
                              .setBounds(offset ? -1 : 0, 1)
                              .setValueChangedAction(new SliderValueUpdatedAction()
                              {
                                  @Override
                                  public void execute(GuiSlider slider)
                                  {
                                      changePlacement(placement, slider.getPosition());
                                  }

                                  @Override
                                  public void undo(GuiSlider slider)
                                  {
                                      // Not on the undo stack
                                  }
                              })
                              .setPosition(X + LABEL_WIDTH, PLACEMENT_Y + placement.ordinal() * PLACEMENT_STEP)
                              .setSize(SLIDER_WIDTH, PLACEMENT_HEIGHT)
                              .setFillcolour(parent.getUiConfig().getActiveColor())
                              .setInfoText(offset
                                  ? "Shifts the image inside the geometric correction"
                                  : "Scales the image inside the geometric correction, around its centre")
                              .addVisibility(ignored -> selectedOutput() != null)
                              .setGroupIndex(groupIndex);
        slider.setTitle(null);
        return slider;
    }

    /**
     * Puts every placement slider on the value the output has.
     */
    private void followOutput(String id)
    {
        for (Placement each : Placement.values())
        {
            GuiSlider slider = placementSliders[each.ordinal()];
            float     actual = outputManager.getPlacement(id, each);
            if (slider != null && slider.getPosition() != actual)
            {
                slider.setPosition(actual);
                // Ends any easing towards a value past the edge, which would otherwise keep pushing against it
                slider.reachValue(actual);
            }
        }
    }

    /**
     * Changes one part of the placement from its slider. With linked sizes, a size changes the other size too. The
     * output keeps its image inside the bounds by limiting the offsets, so afterwards every slider is put back on
     * the value the output actually took: a slider can't be dragged past the edge of the bounds.
     */
    private void changePlacement(Placement placement, float value)
    {
        String id = assignmentUI.getSelectedOutput();
        if (outputManager.areSizesLinked(id) && (placement == Placement.SIZE_X || placement == Placement.SIZE_Y))
        {
            outputManager.setSize(id, value, value);
        }
        else
        {
            outputManager.setPlacement(id, placement, value);
        }
        followOutput(id);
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
            draggedCorner = -1;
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

        if (outputManager.isEtherdream(id))
        {
            int pps = outputManager.getPps(id);
            if (!scanRateSlider.isDragging())
            {
                scanRateSlider.setPosition(pps);
            }
            float scanRateRowY = SCAN_RATE_Y + ROW_HEIGHT / 2f;
            parent.text("Scan rate", X, scanRateRowY);
            parent.text(String.format("%.1f kpps", pps / 1000f), X + LABEL_WIDTH + SLIDER_WIDTH + 20, scanRateRowY);

            // Adjusts itself: only shown
            int   latency     = outputManager.getLatency(id);
            float latencyRowY = LATENCY_Y + ROW_HEIGHT / 2f;
            parent.text("Latency", X, latencyRowY);
            parent.text(latency < 0 ? "not playing" : latency + " ms", X + LABEL_WIDTH, latencyRowY);
            parent.fill(config.getFontColor(), 150);
            parent.text("adjusts automatically to the network", X + LABEL_WIDTH + 120, latencyRowY);
            parent.fill(config.getFontColor());
        }

        // The toggles show the selected output's options; clicking them changes those
        invertXToggle.setState(outputManager.hasOption(id, OutputOption.INVERT_X));
        invertYToggle.setState(outputManager.hasOption(id, OutputOption.INVERT_Y));
        parent.text("Invert", X, INVERT_Y + TOGGLE_HEIGHT / 2f);

        boolean blankDots = outputManager.hasOption(id, OutputOption.BLANK_STATIC_DOTS);
        blankDotsToggle.setState(blankDots);
        parent.text("Safety", X, SAFETY_Y + TOGGLE_HEIGHT / 2f);
        // Right of the Optimisation button
        float statusX = X + LABEL_WIDTH + 2 * (TOGGLE_WIDTH + 20);
        if (!blankDots)
        {
            parent.fill(255, 180, 0);
            parent.text("Static dots are not blanked!", statusX, SAFETY_Y + TOGGLE_HEIGHT / 2f);
        }
        else if (outputManager.getBlankedDotPointCount(id) > 0)
        {
            parent.fill(255, 60, 60);
            parent.text("Blanking a static dot (" + outputManager.getBlankedDotPointCount(id) + " points)", statusX,
                SAFETY_Y + TOGGLE_HEIGHT / 2f);
        }
        parent.fill(config.getFontColor());

        linkSizesToggle.setState(outputManager.areSizesLinked(id));

        // Offset and size of the image inside the bounds; the sliders follow the output unless they're changing it
        for (Placement placement : Placement.values())
        {
            GuiSlider slider = placementSliders[placement.ordinal()];
            float     value  = outputManager.getPlacement(id, placement);
            if (!slider.isDragging())
            {
                slider.setPosition(value);
            }
            float rowY = PLACEMENT_Y + placement.ordinal() * PLACEMENT_STEP + PLACEMENT_HEIGHT / 2f;
            parent.text(placementLabel(placement), X, rowY);
            parent.text(Math.round(value * 100) + " %", X + LABEL_WIDTH + SLIDER_WIDTH + 20, rowY);
        }

        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Geometric correction", X, GEOMETRY_Y);
        if (!outputManager.appliesCorrections(id))
        {
            parent.fill(255, 180, 0);
            parent.text("LSX outputs don't apply intensity, inversion, dot blanking or geometric correction yet.",
                RESET_X + RESET_WIDTH + 20,
                GEOMETRY_Y);
            parent.fill(config.getFontColor());
        }
        int size = Math.max(MIN_EDITOR, Math.min(parent.width - X - 20, parent.height - EDITOR_Y - 50));
        drawBoundsEditor(wrapper.getWrappedOutput(), X, EDITOR_Y, size, size);
    }

    private static String placementLabel(Placement placement)
    {
        return switch (placement)
        {
            case OFFSET_X -> "Offset X";
            case OFFSET_Y -> "Offset Y";
            case SIZE_X -> "Size X";
            case SIZE_Y -> "Size Y";
        };
    }

    /**
     * A toggle that switches an option of the selected output on and off.
     */
    private GuiToggle optionToggle(GUI gui, String title, OutputOption option, int index, int y, int groupIndex)
    {
        GuiToggle toggle = gui.addToggle(title);
        toggle.setEnabledAction(() -> outputManager.setOption(assignmentUI.getSelectedOutput(), option, true))
              .setDisabledAction(() -> outputManager.setOption(assignmentUI.getSelectedOutput(), option, false))
              .setPosition(X + LABEL_WIDTH + index * (TOGGLE_WIDTH + 20), y)
              .setSize(TOGGLE_WIDTH, TOGGLE_HEIGHT)
              .setFontSize(18)
              .setInfoText(title)
              .addVisibility(ignored -> selectedOutput() != null)
              .setGroupIndex(groupIndex);
        // The setters above return GuiButton, so the toggle itself is returned separately
        return toggle;
    }

    private LaserOutputWrapper selectedOutput()
    {
        return outputManager.getOutput(assignmentUI.getSelectedOutput());
    }

    /**
     * The quadrilateral an output projects in. Its corners have handles that can be dragged anywhere in the frame,
     * as long as the shape stays convex.
     */
    private void drawBoundsEditor(LaserOutput output, int x, int y, int w, int h)
    {
        Bounds    bounds  = output.getBounds();
        PVector[] corners = corners(bounds);
        PVector mouse = new PVector(LiveControl.map(parent.mouseX, x, x + w, -1, 1),
            LiveControl.map(parent.mouseY, y, y + h, -1, 1));
        int hovered = cornerAt(corners, x, y, w, h);

        // Not parent.mousePressed: that's also true while a modal on top has the mouse
        boolean pressed = parent.isMousePressed();
        if (!pressed)
        {
            draggedCorner = -1;
        }
        else if (!wasMousePressed && hovered >= 0 && !assignmentUI.isDragging() && !isAnySliderDragging())
        {
            // Grabbed where the mouse is on the handle, so the corner doesn't jump to the mouse
            draggedCorner = hovered;
            grabOffset.set(corners[hovered].x - mouse.x, corners[hovered].y - mouse.y);
        }
        wasMousePressed = pressed;

        if (draggedCorner >= 0)
        {
            PVector target = new PVector(LiveControl.constrain(mouse.x + grabOffset.x, -1, 1),
                LiveControl.constrain(mouse.y + grabOffset.y, -1, 1));
            PVector moved = furthestValid(corners, draggedCorner, target);
            if (!moved.equals(corners[draggedCorner]))
            {
                corners[draggedCorner] = moved;
                setCorner(bounds, draggedCorner, moved);
                outputManager.persistBounds(output, bounds);
            }
        }

        parent.stroke(255, 0, 0);
        parent.strokeWeight(3);
        parent.fill(150, 50, 50);
        parent.beginShape(PConstants.QUADS);
        vertex(corners[LOWER_LEFT], x, y, w, h);
        vertex(corners[UPPER_LEFT], x, y, w, h);
        vertex(corners[UPPER_RIGHT], x, y, w, h);
        vertex(corners[LOWER_RIGHT], x, y, w, h);
        parent.endShape();

        // The area the image ends up in, after its offset and size. Mapped positions have Y up, the editor Y down.
        parent.noFill();
        parent.stroke(255, 200, 0);
        parent.strokeWeight(2);
        parent.beginShape();
        for (float[] corner : new float[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}})
        {
            PVector mapped = output.mapPosition(corner[0], corner[1]);
            vertex(new PVector(mapped.x, -mapped.y), x, y, w, h);
        }
        parent.endShape(PConstants.CLOSE);

        parent.noFill();
        parent.stroke(parent.getUiConfig().getForegroundColor());
        parent.strokeWeight(1);
        parent.rect(x, y, w, h);

        drawHandles(corners, hovered, x, y, w, h);

        parent.fill(parent.getUiConfig().getFontColor());
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Points: " + output.getCurrentFramePointCount(), x, y + h + 8);
    }

    /**
     * The corners of the bounds, clockwise on screen from the upper left, in editor coordinates (-1 to 1, Y down).
     * Copies, so they can be changed without changing the bounds.
     */
    private static PVector[] corners(Bounds bounds)
    {
        return new PVector[]{corner(bounds.getUpperLeft(), -1, -1), corner(bounds.getUpperRight(), 1, -1),
            corner(bounds.getLowerRight(), 1, 1), corner(bounds.getLowerLeft(), -1, 1)};
    }

    /**
     * The corner whose handle is under the mouse (the closest one when handles overlap), or -1.
     */
    private int cornerAt(PVector[] corners, int x, int y, int w, int h)
    {
        int   closest  = -1;
        float distance = GRAB_RADIUS;
        for (int i = 0; i < corners.length; i++)
        {
            float d = PApplet.dist(parent.mouseX, parent.mouseY, LiveControl.map(corners[i].x, -1, 1, x, x + w),
                LiveControl.map(corners[i].y, -1, 1, y, y + h));
            if (d <= distance)
            {
                closest = i;
                distance = d;
            }
        }
        return closest;
    }

    /**
     * How far a corner can go towards the target while the shape stays convex. When the target itself isn't
     * allowed, the corner stops at the edge of what is, and slides along it on whichever axis still has room, so it
     * keeps following the mouse as well as it can.
     */
    private static PVector furthestValid(PVector[] corners, int corner, PVector target)
    {
        PVector from = corners[corner];
        if (!isConvex(corners))
        {
            // Bounds that were already invalid (e.g. from an older version) mustn't lock the corner in place
            return target.copy();
        }
        PVector reached = furthestAlong(corners, corner, from, target);
        // Slide: from where it stopped, try to get the rest of the way on each axis separately
        reached = furthestAlong(corners, corner, reached, new PVector(target.x, reached.y));
        reached = furthestAlong(corners, corner, reached, new PVector(reached.x, target.y));
        return reached;
    }

    private static void setCorner(Bounds bounds, int corner, PVector position)
    {
        PVector copy = position.copy();
        switch (corner)
        {
            case UPPER_LEFT -> bounds.setUpperLeft(copy);
            case UPPER_RIGHT -> bounds.setUpperRight(copy);
            case LOWER_RIGHT -> bounds.setLowerRight(copy);
            case LOWER_LEFT -> bounds.setLowerLeft(copy);
            default -> throw new IllegalArgumentException("No corner " + corner);
        }
    }

    /**
     * A square on every corner, to show it can be dragged. The one being dragged, or else the one under the mouse,
     * is bigger and in the active colour.
     */
    private void drawHandles(PVector[] corners, int hovered, int x, int y, int w, int h)
    {
        parent.rectMode(PConstants.CENTER);
        parent.strokeWeight(2);
        parent.stroke(255);
        for (int i = 0; i < corners.length; i++)
        {
            boolean active = i == draggedCorner || (draggedCorner < 0 && i == hovered);
            int     size   = active ? HANDLE_SIZE + 4 : HANDLE_SIZE;
            parent.fill(active ? parent.getUiConfig().getActiveColor() : parent.color(60));
            parent.rect(LiveControl.map(corners[i].x, -1, 1, x, x + w),
                LiveControl.map(corners[i].y, -1, 1, y, y + h), size, size);
        }
        parent.rectMode(PConstants.CORNER);
    }

    /**
     * A copy of a corner, or the frame's corner when it was never set (Bounds uses those then too).
     */
    private static PVector corner(PVector corner, float defaultX, float defaultY)
    {
        return corner == null ? new PVector(defaultX, defaultY) : corner.copy();
    }

    /**
     * Whether the corners, clockwise on screen, make a convex shape that turns the same way as the frame at every
     * corner. With four corners that also rules out shapes that cross themselves, and mirrored shapes.
     */
    private static boolean isConvex(PVector[] corners)
    {
        for (int i = 0; i < corners.length; i++)
        {
            PVector previous = corners[(i + corners.length - 1) % corners.length];
            PVector current  = corners[i];
            PVector next     = corners[(i + 1) % corners.length];
            float turn = (current.x - previous.x) * (next.y - current.y)
                - (current.y - previous.y) * (next.x - current.x);
            if (turn < MIN_TURN)
            {
                return false;
            }
        }
        return true;
    }

    /**
     * The furthest point on the straight line from {@code from} (which must be valid) to {@code to} that keeps the
     * shape convex.
     */
    private static PVector furthestAlong(PVector[] corners, int corner, PVector from, PVector to)
    {
        PVector[] candidate = corners.clone();
        candidate[corner] = to;
        if (isConvex(candidate))
        {
            return to.copy();
        }
        float valid   = 0;
        float invalid = 1;
        for (int i = 0; i < 16; i++)
        {
            float t = (valid + invalid) / 2;
            candidate[corner] = PVector.lerp(from, to, t);
            if (isConvex(candidate))
            {
                valid = t;
            }
            else
            {
                invalid = t;
            }
        }
        return PVector.lerp(from, to, valid);
    }

    private boolean isAnySliderDragging()
    {
        if (intensitySlider.isDragging() || scanRateSlider.isDragging())
        {
            return true;
        }
        for (GuiSlider slider : placementSliders)
        {
            if (slider.isDragging())
            {
                return true;
            }
        }
        return false;
    }

    private void vertex(PVector corner, int x, int y, int w, int h)
    {
        parent.vertex(LiveControl.map(corner.x, -1, 1, x, x + w), LiveControl.map(corner.y, -1, 1, y, y + h));
    }

}
