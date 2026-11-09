package be.cmbsoft.livecontrol.actions;

import java.util.List;

import be.cmbsoft.livecontrol.OutputManager;
import cmbsoft.cgui.actions.UndoableAction;

/**
 * Changes which outputs are in which matrix output slots (undoable). The change runs the first time; undo and redo
 * then switch between the slots from before and after it.
 */
public class ChangeOutputSlotsAction extends UndoableAction
{
    private final OutputManager outputManager;
    private final Runnable      change;
    private       List<String>  before;
    private       List<String>  after;

    public ChangeOutputSlotsAction(OutputManager outputManager, Runnable change)
    {
        this.outputManager = outputManager;
        this.change = change;
    }

    @Override
    public void execute()
    {
        if (after == null)
        {
            before = outputManager.getSlots();
            change.run();
            after = outputManager.getSlots();
        }
        else
        {
            outputManager.setSlots(after);
        }
    }

    @Override
    public void undo()
    {
        outputManager.setSlots(before);
    }

}
