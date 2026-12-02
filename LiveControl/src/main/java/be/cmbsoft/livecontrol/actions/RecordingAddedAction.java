package be.cmbsoft.livecontrol.actions;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.settings.MatrixRecording;
import cmbsoft.cgui.actions.IAction;
import cmbsoft.cgui.actions.UndoableAction;

/**
 * A recording of the matrix that was just stored. Goes on the undo stack once it happened (see
 * {@link LiveControl#recordAction(UndoableAction)}): undoing removes the recording, redoing puts it back (not playing).
 */
public class RecordingAddedAction extends UndoableAction implements IAction
{
    private final LiveControl     parent;
    private final int             index;
    private       MatrixRecording removed;

    public RecordingAddedAction(LiveControl parent, int index)
    {
        this.parent = parent;
        this.index = index;
    }

    @Override
    public void execute()
    {
        if (removed != null)
        {
            parent.restoreRecording(index, removed);
            removed = null;
        }
    }

    @Override
    public void undo()
    {
        removed = parent.removeRecording(index);
    }

}
