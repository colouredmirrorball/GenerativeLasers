package be.cmbsoft.livecontrol.mapping;

import java.util.List;

/**
 * Keeps an output's placement a quadrilateral a laser can actually cover: convex, and not mirrored (mirroring is what
 * the output's Invert options are for). Corners are in {@link OutputPlacement} order: upper left, upper right, lower
 * right, lower left, Y up, so going round them turns clockwise.
 */
public final class QuadGeometry
{
    // Smallest turn allowed at every corner (cross product of its edges, in scene units): keeps corners from
    // collapsing onto each other or onto an edge
    private static final float MIN_TURN = 0.002f;

    private QuadGeometry()
    {
    }

    /**
     * Moves a corner as far towards a target as it can go while the shape stays valid. When the target itself isn't
     * allowed, the corner stops at the edge of what is, and slides along it on whichever axis still has room, so it
     * keeps following the mouse as well as it can.
     */
    public static void moveCorner(List<ScenePoint> corners, int corner, float targetX, float targetY)
    {
        float[] xy = ScenePoint.flatten(corners);
        if (!isValid(xy))
        {
            // Already invalid (edited by hand): don't lock the corner in place
            corners.get(corner).set(targetX, targetY);
            return;
        }
        float[] reached = furthestAlong(xy, corner, xy[2 * corner], xy[2 * corner + 1], targetX, targetY);
        reached = furthestAlong(xy, corner, reached[0], reached[1], targetX, reached[1]);
        reached = furthestAlong(xy, corner, reached[0], reached[1], reached[0], targetY);
        corners.get(corner).set(reached[0], reached[1]);
    }

    /**
     * Whether the corners make a convex quadrilateral that turns clockwise at every corner.
     */
    public static boolean isValid(float[] xy)
    {
        int count = xy.length / 2;
        for (int i = 0; i < count; i++)
        {
            int   previous = (i + count - 1) % count;
            int   next     = (i + 1) % count;
            float ax       = xy[2 * i] - xy[2 * previous];
            float ay       = xy[2 * i + 1] - xy[2 * previous + 1];
            float bx       = xy[2 * next] - xy[2 * i];
            float by       = xy[2 * next + 1] - xy[2 * i + 1];
            // Clockwise with Y up is a negative cross product
            if (ax * by - ay * bx > -MIN_TURN)
            {
                return false;
            }
        }
        return true;
    }

    private static float[] furthestAlong(float[] xy, int corner, float fromX, float fromY, float toX, float toY)
    {
        float[] candidate = xy.clone();
        candidate[2 * corner] = toX;
        candidate[2 * corner + 1] = toY;
        if (isValid(candidate))
        {
            return new float[]{toX, toY};
        }
        float valid   = 0;
        float invalid = 1;
        for (int i = 0; i < 16; i++)
        {
            float t = (valid + invalid) / 2;
            candidate[2 * corner] = fromX + (toX - fromX) * t;
            candidate[2 * corner + 1] = fromY + (toY - fromY) * t;
            if (isValid(candidate))
            {
                valid = t;
            }
            else
            {
                invalid = t;
            }
        }
        return new float[]{fromX + (toX - fromX) * valid, fromY + (toY - fromY) * valid};
    }

}
