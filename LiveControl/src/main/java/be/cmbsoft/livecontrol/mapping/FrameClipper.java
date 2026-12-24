package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

import be.cmbsoft.ilda.IldaPoint;

/**
 * Switches the laser off wherever a frame would light up a region, exactly at the region's edge: lit lines that cross
 * the edge are split there, so not even part of a line is drawn inside.
 * <p>
 * As in ILDA, the line to a point is drawn the way the point is: lit or blanked, in its colour.
 */
public final class FrameClipper
{
    // Pieces of a line shorter than this (as a fraction of the line) are left out: they're rounding errors at a corner
    private static final float MIN_PIECE = 1e-5f;

    private FrameClipper()
    {
    }

    /**
     * A copy of the frame with everything that would be lit inside the region blanked. The result is in a tidy form:
     * every run of lit points starts with a blanked copy of its first point, so the laser moves there switched off,
     * and blanked points in between are left out. The points passed in are left alone.
     * <p>
     * When the region is empty, the points are returned as they are.
     */
    public static List<IldaPoint> blankInside(List<IldaPoint> points, Region region)
    {
        if (region.isEmpty())
        {
            return points;
        }
        List<IldaPoint>  result    = new ArrayList<>(points.size() + 16);
        List<IldaPoint>  run       = new ArrayList<>();
        Region.Crossings crossings = new Region.Crossings();
        IldaPoint        previous  = null;
        for (IldaPoint point : points)
        {
            if (previous == null)
            {
                if (!point.isBlanked() && !region.contains(point.getX(), point.getY()))
                {
                    run.add(new IldaPoint(point));
                }
                previous = point;
                continue;
            }
            if (point.isBlanked())
            {
                endRun(run, result);
                previous = point;
                continue;
            }
            crossings.clear();
            region.addCrossings(previous.getX(), previous.getY(), point.getX(), point.getY(), crossings);
            crossings.sort();
            float from = 0;
            for (int i = 0; i <= crossings.size(); i++)
            {
                float to = i < crossings.size() ? crossings.get(i) : 1;
                if (to - from < MIN_PIECE && i < crossings.size())
                {
                    continue;
                }
                float middle = (from + to) / 2;
                boolean inside = region.contains(lerp(previous.getX(), point.getX(), middle),
                    lerp(previous.getY(), point.getY(), middle));
                if (inside)
                {
                    endRun(run, result);
                }
                else
                {
                    if (run.isEmpty())
                    {
                        run.add(between(previous, point, from));
                    }
                    run.add(to >= 1 ? new IldaPoint(point) : between(previous, point, to));
                }
                from = to;
            }
            previous = point;
        }
        endRun(run, result);
        return result;
    }

    /**
     * Puts a run of lit points in the result, after a blanked copy of its first point, and empties it.
     */
    static void endRun(List<IldaPoint> run, List<IldaPoint> result)
    {
        if (run.isEmpty())
        {
            return;
        }
        IldaPoint lead = new IldaPoint(run.getFirst());
        lead.setBlanked(true);
        result.add(lead);
        result.addAll(run);
        run.clear();
    }

    static float lerp(float a, float b, float t)
    {
        return a + (b - a) * t;
    }

    /**
     * A lit point part of the way from a to b, in b's colour (the line to b is drawn in b's colour).
     */
    static IldaPoint between(IldaPoint a, IldaPoint b, float t)
    {
        IldaPoint point = new IldaPoint(b);
        point.setPosition(lerp(a.getX(), b.getX(), t), lerp(a.getY(), b.getY(), t), lerp(a.getZ(), b.getZ(), t));
        point.setBlanked(false);
        return point;
    }

}
