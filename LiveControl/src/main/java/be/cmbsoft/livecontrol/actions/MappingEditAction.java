package be.cmbsoft.livecontrol.actions;

import be.cmbsoft.livecontrol.mapping.ProjectionMapper;
import cmbsoft.cgui.actions.UndoableAction;

/**
 * A change to the projection mapping (undoable): the mapping settings before and after it, as snapshots. The change
 * has already happened when this is made, so put it on the undo stack with LiveControl.recordAction(). Changes that go
 * on (a corner nudged with the arrow keys, again and again) can keep extending it, see {@link #setAfter(String)}.
 */
public class MappingEditAction extends UndoableAction
{
    private final ProjectionMapper mapper;
    private final String           before;
    private       String           after;

    public MappingEditAction(ProjectionMapper mapper, String before, String after)
    {
        this.mapper = mapper;
        this.before = before;
        this.after = after;
    }

    @Override
    public void execute()
    {
        mapper.restore(after);
    }

    @Override
    public void undo()
    {
        mapper.restore(before);
    }

    public void setAfter(String after)
    {
        this.after = after;
    }

}
