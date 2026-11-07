package be.cmbsoft.livecontrol.fx;

import java.util.List;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.LiveControl;

public abstract class Effect
{
    public abstract List<IldaPoint> apply(List<IldaPoint> points);

    /**
     * Applies the effect to the frame of one matrix row. Effects that keep state per row override this; by default
     * every row is treated the same.
     */
    public List<IldaPoint> apply(int row, List<IldaPoint> points)
    {
        return apply(points);
    }

    public abstract void update(ProgramState state);

    public abstract void display(LiveControl parent, int x, int y, int w, int h);

}
