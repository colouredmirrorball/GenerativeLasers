package be.cmbsoft.livecontrol.actions;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.settings.MatrixRecording;
import cmbsoft.cgui.actions.IAction;
import cmbsoft.cgui.actions.UndoableAction;

/**
 * Deletes a recording of the matrix; undoing puts it back in its place (not playing).
 */
public class DeleteRecordingAction extends UndoableAction implements IAction
{
    private final LiveControl     parent;
    private final int             index;
    private       MatrixRecording deleted;

    public DeleteRecordingAction(LiveControl parent, int index)
    {
        this.parent = parent;
        this.index = index;
    }

    @Override
    public void execute()
    {
        deleted = parent.removeRecording(index);
    }

    @Override
    public void undo()
    {
        if (deleted != null)
        {
            parent.restoreRecording(index, deleted);
        }
    }

}
