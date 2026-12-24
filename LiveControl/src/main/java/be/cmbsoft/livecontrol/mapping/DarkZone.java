package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

/**
 * A part of the scene no mapped laser may light up, whatever it's asked to draw: a window, a door, a balcony with
 * people on it. Lines that cross it are switched off exactly at its edge.
 */
public class DarkZone
{
    private String           name    = "Zone";
    private boolean          enabled = true;
    private List<ScenePoint> points  = new ArrayList<>();

    public DarkZone()
    {
    }

    public DarkZone(String name, List<ScenePoint> points)
    {
        this.name = name;
        setPoints(points);
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name == null ? "Zone" : name;
    }

    /**
     * Only an enabled zone blanks anything; a disabled one is kept to switch on again.
     */
    public boolean isEnabled()
    {
        return enabled;
    }

    public void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    public List<ScenePoint> getPoints()
    {
        return points;
    }

    public void setPoints(List<ScenePoint> points)
    {
        this.points = points == null ? new ArrayList<>() : new ArrayList<>(points.stream().filter(
            java.util.Objects::nonNull).toList());
    }

    /**
     * The zone as a region to clip with; an empty region when it has fewer than three corners.
     */
    public Region toRegion()
    {
        return Region.polygon(ScenePoint.flatten(points));
    }

}
