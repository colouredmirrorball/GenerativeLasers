package be.cmbsoft.livecontrol.actions;

import be.cmbsoft.livecontrol.Matrix;
import be.cmbsoft.livecontrol.SourceWrapper;
import cmbsoft.cgui.widgets.actions.UndoableAction;

/**
 * Replaces the source of a matrix row. Undo restores the previous wrapper instance, so its state
 * (current frame,
 * position, workspaces...) comes back as it was.
 */
public class ReplaceSourceAction extends UndoableAction {

    private final Matrix matrix;
    private final int row;
    private final SourceWrapper newSource;
    private SourceWrapper previousSource;

    public ReplaceSourceAction(Matrix matrix, int row, SourceWrapper newSource) {
        super();
        this.matrix = matrix;
        this.row = row;
        this.newSource = newSource;
    }

    @Override
    public void execute() {
        previousSource = matrix.getSource(row);
        matrix.setSource(row, newSource);
    }

    @Override
    public void undo() {
        matrix.setSource(row, previousSource);
    }

}
