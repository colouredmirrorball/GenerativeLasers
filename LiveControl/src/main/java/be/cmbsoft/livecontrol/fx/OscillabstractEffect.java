package be.cmbsoft.livecontrol.fx;

import java.util.List;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.LiveControl;

/**
 * Placeholder for an effect driven by an Oscillabstract workspace. For now it passes the points through unchanged.
 */
public class OscillabstractEffect extends Effect
{
    @Override
    public List<IldaPoint> apply(List<IldaPoint> points)
    {
        // TODO: process the points with an Oscillabstract workspace
        return points;
    }

    @Override
    public void update(ProgramState state)
    {

    }

    @Override
    public void display(LiveControl parent, int x, int y, int w, int h)
    {

    }

}
