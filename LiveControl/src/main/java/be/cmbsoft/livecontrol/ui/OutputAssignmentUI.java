package be.cmbsoft.livecontrol.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.Matrix;
import be.cmbsoft.livecontrol.OutputManager;
import be.cmbsoft.livecontrol.actions.ChangeOutputSlotsAction;
import cmbsoft.cgui.widgets.DragSource;
import cmbsoft.cgui.widgets.DropTarget;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GUIContainer;
import cmbsoft.cgui.widgets.GuiDragAndDrop;
import cmbsoft.cgui.widgets.GuiDraggableItem;
import cmbsoft.cgui.widgets.GuiDropList;
import cmbsoft.cgui.widgets.GuiDropSlot;
import cmbsoft.cgui.widgets.PositionCalculator;
import processing.core.PVector;

/**
 * The part of the Outputs tab where outputs are put in the matrix output slots: a list of the outputs that aren't in
 * a slot (configured or detected), and a slot per matrix output column. Outputs are dragged from the list to a slot,
 * between slots, or back to the list. An output dropped on a slot that's taken pushes the output in it back to the
 * list.
 * <p>
 * The widgets only show what the {@link OutputManager} says; call {@link #refresh()} every frame the tab is shown.
 */
public class OutputAssignmentUI
{
    public static final  int LIST_X       = 10;
    public static final  int LIST_WIDTH   = 400;
    public static final  int SLOTS_X      = LIST_X + LIST_WIDTH + 30;
    public static final  int SLOTS_WIDTH  = 440;
    /**
     * Right of the slots, where the output configuration panel goes.
     */
    public static final int RIGHT_EDGE = SLOTS_X + SLOTS_WIDTH;
    public static final  int HEADER_Y     = 180;
    public static final  int TOP          = 220;
    private static final int SLOT_HEIGHT  = 64;
    private static final int SLOT_SPACING = 10;
    private static final int ITEM_HEIGHT  = 48;
    private static final int FONT_SIZE    = 18;

    private final LiveControl                           parent;
    private final OutputManager                         outputManager;
    private final GuiDropList<String>                   list;
    private final List<GuiDropSlot<String>>             slots = new ArrayList<>();
    private final GuiDragAndDrop<String>                dragAndDrop;
    // One item per output id, made once and reused, so a dragged item stays the same object
    private final Map<String, GuiDraggableItem<String>> items = new HashMap<>();
    private final int                                   connectedColour;
    private final int                                   disconnectedColour;
    // The configured output whose geometric correction is being edited, or null
    private       String                                selectedOutput;

    public OutputAssignmentUI(GUI gui, LiveControl parent, OutputManager outputManager, int groupIndex)
    {
        this.parent = parent;
        this.outputManager = outputManager;
        UIConfig config = parent.getUiConfig();
        connectedColour = parent.color(0, 220, 0);
        disconnectedColour = parent.color(220, 0, 0);

        gui.addLabel("Available outputs").setPosition(LIST_X, HEADER_Y).setSize(LIST_WIDTH, 32).setFontSize(24)
           .setTextColour(config.getFontColor()).setGroupIndex(groupIndex);
        gui.addLabel("Matrix outputs").setPosition(SLOTS_X, HEADER_Y).setSize(SLOTS_WIDTH, 32).setFontSize(24)
           .setTextColour(config.getFontColor()).setGroupIndex(groupIndex);

        list = gui.<String>addDropList()
                  .setItemHeight(ITEM_HEIGHT)
                  .setEmptyText("No other outputs found.\nDrop an output here to take it out of its slot.")
                  .setTextColour(config.getFontColor())
                  .setPosition(LIST_X, TOP)
                  .setSize(new PositionCalculator()
                  {
                      @Override
                      public PVector updatePosition(GUIContainer container, int width, int height)
                      {
                          return new PVector(LIST_WIDTH, Math.max(ITEM_HEIGHT + 16, container.getHeight() - TOP - 20));
                      }
                  })
                  .setFontSize(FONT_SIZE)
                  .setInfoText("Drag an output to a matrix output slot")
                  .setGroupIndex(groupIndex);

        dragAndDrop = gui.<String>addDragAndDrop().setDropHandler(this::dropped).addSourceAndTarget(list);
        dragAndDrop.setGroupIndex(groupIndex);

        for (int i = 0; i < Matrix.MAX_OUTPUTS; i++)
        {
            int index = i;
            GuiDropSlot<String> slot = gui.<String>addDropSlot("Output " + (i + 1))
                                          .setLabelWidth(110)
                                          .setTextColour(config.getFontColor())
                                          .setPosition(SLOTS_X, TOP + i * (SLOT_HEIGHT + SLOT_SPACING))
                                          .setSize(SLOTS_WIDTH, SLOT_HEIGHT)
                                          .setFontSize(FONT_SIZE)
                                          .setInfoText("Matrix output column " + (i + 1))
                                          // Only as many slots as the matrix has output columns
                                          .addVisibility(ignored -> index < parent.getLaserMatrix().getOutputs())
                                          .setGroupIndex(groupIndex);
            slots.add(slot);
            dragAndDrop.addSourceAndTarget(slot);
        }
    }

    private void dropped(GuiDraggableItem<String> item, DragSource<String> origin, DropTarget<String> target)
    {
        String id = item.getPayload();
        int    to = slots.indexOf(target);
        if (to >= 0)
        {
            if (!id.equals(outputManager.getSlot(to)))
            {
                parent.doAction(new ChangeOutputSlotsAction(outputManager, () -> outputManager.assign(id, to)));
            }
        }
        else if (target == list && origin != list)
        {
            parent.doAction(new ChangeOutputSlotsAction(outputManager, () -> outputManager.unassign(id)));
        }
        refresh();
    }

    /**
     * Brings the list and the slots up to date with the output manager.
     */
    public void refresh()
    {
        list.setItems(outputManager.getUnassigned().stream().map(this::item).toList());
        for (int i = 0; i < slots.size(); i++)
        {
            String id = outputManager.getSlot(i);
            slots.get(i).setItem(id == null ? null : item(id));
        }
        // Only configured outputs have a geometric correction; a detected one gets configured when it's put in a slot
        items.forEach((id, item) -> item.setToggleShown(outputManager.isConfigured(id)));
        if (!outputManager.isConfigured(selectedOutput))
        {
            selectedOutput = null;
        }
    }

    private GuiDraggableItem<String> item(String id)
    {
        return items.computeIfAbsent(id, key -> new GuiDraggableItem<>(parent, key, outputManager.getLabel(key))
            .setStatusColour(() -> outputManager.isConnected(key) ? connectedColour : disconnectedColour)
            .setToggle("Configure", () -> key.equals(selectedOutput), () -> toggleSelection(key))
            .setTextColour(parent.getUiConfig().getFontColor())
            .setFontSize(FONT_SIZE));
    }

    /**
     * Selects an output for the geometric correction editor, or deselects it when it already was. Only one output is
     * selected at a time.
     */
    private void toggleSelection(String id)
    {
        selectedOutput = id.equals(selectedOutput) ? null : id;
    }

    /**
     * The id of the configured output whose geometric correction is edited, or null when none is selected.
     */
    public String getSelectedOutput()
    {
        return selectedOutput;
    }

    /**
     * Whether an output is being dragged, so other mouse handling on the tab can stay out of the way.
     */
    public boolean isDragging()
    {
        return dragAndDrop.isActive();
    }

}
