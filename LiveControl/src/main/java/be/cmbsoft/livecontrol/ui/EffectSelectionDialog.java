package be.cmbsoft.livecontrol.ui;

import java.util.List;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.fx.EffectType;
import be.cmbsoft.livecontrol.fx.OscillabstractEffect;
import processing.core.PVector;


/**
 * Lets the user pick the effect of one of the matrix effect columns, or edit the workspace of an Oscillabstract
 * effect.
 */
public class EffectSelectionDialog extends SelectionDialog<EffectType>
{

    private int     column;
    private boolean currentEditable;

    public EffectSelectionDialog(LiveControl parent)
    {
        super(parent, List.of(EffectType.values()));

        gui.addButton("Edit")
           .setPosition(relative((x, y) -> new PVector(
               x + panelWidth() - PADDING - 2 * BUTTON_WIDTH - BUTTON_GAP, buttonY(y))))
           .setSize(BUTTON_WIDTH, BUTTON_HEIGHT)
           .setFontSize(28)
           .setInfoText("Edit the workspace of this effect")
           .addVisibility(ignored -> currentEditable)
           .setPressAction(this::editCurrent);
    }

    private void editCurrent()
    {
        close();
        parent.editEffect(column);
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

    public void open(int column)
    {
        this.column = column;
        currentEditable = parent.getLaserMatrix().getEffect(column) instanceof OscillabstractEffect;
        openWith(EffectType.of(parent.getLaserMatrix().getEffect(column)).orElse(null));
    }

}
