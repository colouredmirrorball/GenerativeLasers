package be.cmbsoft.livecontrol.ui;

import java.util.List;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.fx.EffectType;


/**
 * Lets the user pick the effect of one of the matrix effect columns.
 */
public class EffectSelectionDialog extends SelectionDialog<EffectType>
{

    private int column;

    public EffectSelectionDialog(LiveControl parent)
    {
        super(parent, List.of(EffectType.values()));
    }

    public void open(int column)
    {
        this.column = column;
        openWith(EffectType.of(parent.getLaserMatrix().getEffect(column)).orElse(null));
    }

    @Override
    protected String title()
    {
        return "Select effect " + (column + 1);
    }

    @Override
    protected void onSelect(EffectType type)
    {
        parent.replaceEffect(column, type);
    }

}
