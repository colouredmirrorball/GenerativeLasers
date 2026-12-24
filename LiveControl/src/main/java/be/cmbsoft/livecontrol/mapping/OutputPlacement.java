package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Where a laser's frame lands in the scene: the four scene positions its frame corners end up at, upper left, upper
 * right, lower right, lower left. A laser that shines at the surface at an angle covers a quadrilateral that isn't a
 * rectangle; the mapping corrects for that.
 * <p>
 * Only a mapped output is part of the scene: it gets the scene's content, and the dark zones apply to everything it
 * draws.
 */
public class OutputPlacement
{
    public static final int UPPER_LEFT  = 0;
    public static final int UPPER_RIGHT = 1;
    public static final int LOWER_RIGHT = 2;
    public static final int LOWER_LEFT  = 3;

    private boolean          mapped;
    private List<ScenePoint> corners = defaultCorners(0);

    /**
     * The corners covering the whole scene.
     */
    public static List<ScenePoint> sceneCorners()
    {
        return new ArrayList<>(List.of(new ScenePoint(-1, 1), new ScenePoint(1, 1), new ScenePoint(1, -1),
            new ScenePoint(-1, -1)));
    }

    public boolean isMapped()
    {
        return mapped;
    }

    public void setMapped(boolean mapped)
    {
        this.mapped = mapped;
    }

    public List<ScenePoint> getCorners()
    {
        return corners;
    }

    /**
     * Anything but four corners (from a file edited by hand) is replaced by the default.
     */
    public void setCorners(List<ScenePoint> corners)
    {
        // Not contains(null): immutable lists throw on that
        this.corners = corners == null || corners.size() != 4 || corners.stream().anyMatch(Objects::isNull)
            ? defaultCorners(0) : new ArrayList<>(corners);
    }

    /**
     * A rectangle a bit smaller than the scene, moved a little for every next output so new outputs don't hide
     * behind each other.
     */
    public static List<ScenePoint> defaultCorners(int index)
    {
        float shift = (index % 5) * 0.06f;
        float left  = -0.8f + shift;
        float right = 0.8f + shift - 0.24f;
        float top   = 0.8f - shift;
        float under = -0.8f - shift + 0.24f;
        return new ArrayList<>(List.of(new ScenePoint(left, top), new ScenePoint(right, top),
            new ScenePoint(right, under), new ScenePoint(left, under)));
    }

    /**
     * x0, y0, ... of the corners, in their order.
     */
    @JsonIgnore
    public float[] getFlatCorners()
    {
        return ScenePoint.flatten(corners);
    }

    /**
     * Where the middle of the frame lands: the average of the corners, which is close enough to label it.
     */
    @JsonIgnore
    public ScenePoint getCentroid()
    {
        float x = 0, y = 0;
        for (ScenePoint corner : corners)
        {
            x += corner.getX() / 4;
            y += corner.getY() / 4;
        }
        return new ScenePoint(x, y);
    }

}
