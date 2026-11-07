package be.cmbsoft.livecontrol.actions;

import be.cmbsoft.livecontrol.Matrix;
import be.cmbsoft.livecontrol.fx.Effect;
import cmbsoft.cgui.actions.UndoableAction;

/**
 * Replaces the effect of a matrix effect column. Undo restores the previous effect instance, with its state.
 */
public class ReplaceEffectAction extends UndoableAction
{

    private final Matrix matrix;
    private final int    column;
    private final Effect newEffect;
    private       Effect previousEffect;

    public ReplaceEffectAction(Matrix matrix, int column, Effect newEffect)
    {
        super();
        this.matrix = matrix;
        this.column = column;
        this.newEffect = newEffect;
    }

    @Override
    public void execute()
    {
        previousEffect = matrix.getEffect(column);
        matrix.setEffect(column, newEffect);
    }

    @Override
    public void undo()
    {
        matrix.setEffect(column, previousEffect);
    }

}
