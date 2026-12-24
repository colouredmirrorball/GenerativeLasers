package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import be.cmbsoft.ilda.IldaPoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameClipperTest
{
    private static final float  EPSILON = 1e-4f;
    private static final Region SQUARE  = Region.polygon(new float[]{-0.5f, 0.5f, 0.5f, 0.5f, 0.5f, -0.5f, -0.5f,
        -0.5f});
    // An L: the upper right quarter of the square is missing
    private static final Region L_SHAPE = Region.polygon(new float[]{-0.5f, 0.5f, 0, 0.5f, 0, 0, 0.5f, 0, 0.5f,
        -0.5f, -0.5f, -0.5f});

    @Test
    void anEmptyRegionLeavesTheFrameAlone()
    {
        List<IldaPoint> frame = List.of(blank(0, 0), lit(1, 1));
        assertSame(frame, FrameClipper.blankInside(frame, Region.EMPTY));
    }

    private static IldaPoint blank(float x, float y)
    {
        return new IldaPoint(x, y, 0, 0, 0, 0, true);
    }

    private static IldaPoint lit(float x, float y)
    {
        return new IldaPoint(x, y, 0, 255, 255, 255, false);
    }

    @Test
    void aLineThroughAZoneIsSplitAtItsEdges()
    {
        List<IldaPoint> result = FrameClipper.blankInside(List.of(blank(-1, 0), lit(1, 0)), SQUARE);
        // Two runs, each with a blanked lead: (-1, 0) to (-0.5, 0) and (0.5, 0) to (1, 0)
        assertEquals(6, result.size());
        assertTrue(result.get(0).isBlanked());
        assertPoint(-1, 0, result.get(1));
        assertPoint(-0.5f, 0, result.get(2));
        assertTrue(result.get(3).isBlanked());
        assertPoint(0.5f, 0, result.get(4));
        assertPoint(1, 0, result.get(5));
    }

    private static void assertPoint(float x, float y, IldaPoint point)
    {
        assertEquals(x, point.getX(), EPSILON);
        assertEquals(y, point.getY(), EPSILON);
        assertFalse(point.isBlanked());
    }

    @Test
    void aLineInsideAZoneDisappears()
    {
        List<IldaPoint> result = FrameClipper.blankInside(List.of(blank(-0.2f, 0), lit(0.2f, 0.1f)), SQUARE);
        assertTrue(result.stream().allMatch(IldaPoint::isBlanked));
    }

    @Test
    void theColourOfTheLineIsKept()
    {
        IldaPoint       red    = new IldaPoint(1, 0, 0, 255, 0, 0, false);
        List<IldaPoint> result = FrameClipper.blankInside(List.of(blank(-1, 0), red), SQUARE);
        assertEquals(0xFF0000, result.get(5).getColour());
        assertEquals(0xFF0000, result.get(4).getColour());
    }

    @Test
    void aConcaveZoneOnlyBlanksWhatsInside()
    {
        // Along y = 0.25 the L only covers x from -0.5 to 0
        List<IldaPoint> result = FrameClipper.blankInside(List.of(blank(-1, 0.25f), lit(1, 0.25f)), L_SHAPE);
        assertTrue(litLength(result) > 1.49f && litLength(result) < 1.51f, "lit length " + litLength(result));
    }

    private static float litLength(List<IldaPoint> points)
    {
        float length = 0;
        for (int i = 1; i < points.size(); i++)
        {
            if (!points.get(i).isBlanked())
            {
                length += distance(points.get(i - 1), points.get(i));
            }
        }
        return length;
    }

    private static float distance(IldaPoint a, IldaPoint b)
    {
        float dx = b.getX() - a.getX();
        float dy = b.getY() - a.getY();
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /**
     * Whatever frame goes in, nothing lit comes out inside the zone, and everything lit outside it is still there.
     */
    @Test
    void randomFramesNeverLightUpTheZone()
    {
        Random random = new Random(42);
        for (int attempt = 0; attempt < 300; attempt++)
        {
            Region          zone  = attempt % 2 == 0 ? L_SHAPE : randomPolygon(random);
            List<IldaPoint> frame = new ArrayList<>();
            for (int i = 0; i < 20; i++)
            {
                float x = random.nextFloat() * 2.4f - 1.2f;
                float y = random.nextFloat() * 2.4f - 1.2f;
                frame.add(random.nextInt(5) == 0 ? blank(x, y) : lit(x, y));
            }
            List<IldaPoint> result = FrameClipper.blankInside(frame, zone);
            for (int i = 1; i < result.size(); i++)
            {
                IldaPoint a = result.get(i - 1);
                IldaPoint b = result.get(i);
                if (b.isBlanked())
                {
                    continue;
                }
                // Anywhere along a lit line, except right on the edge of the zone
                for (float t = 0.02f; t < 0.99f; t += 0.0625f)
                {
                    float x = a.getX() + (b.getX() - a.getX()) * t;
                    float y = a.getY() + (b.getY() - a.getY()) * t;
                    assertFalse(zone.contains(x, y) && zone.contains(x + 1e-3f, y) && zone.contains(x - 1e-3f, y)
                            && zone.contains(x, y + 1e-3f) && zone.contains(x, y - 1e-3f),
                        "Lit inside the zone at " + x + ", " + y + " (attempt " + attempt + ")");
                }
            }
            assertEquals(litLengthOutside(frame, zone), litLength(result), 0.02f, "attempt " + attempt);
        }
    }

    private static Region randomPolygon(Random random)
    {
        int     corners = 3 + random.nextInt(6);
        float[] xy      = new float[corners * 2];
        // Round a centre, at increasing angles: not self-intersecting, possibly concave
        float cx = random.nextFloat() - 0.5f;
        float cy = random.nextFloat() - 0.5f;
        for (int i = 0; i < corners; i++)
        {
            double angle  = Math.PI * 2 * i / corners;
            float  radius = 0.2f + random.nextFloat() * 0.6f;
            xy[2 * i] = cx + (float) Math.cos(angle) * radius;
            xy[2 * i + 1] = cy + (float) Math.sin(angle) * radius;
        }
        return Region.polygon(xy);
    }

    /**
     * The lit length of a frame outside a region, measured by sampling.
     */
    private static float litLengthOutside(List<IldaPoint> points, Region region)
    {
        float length = 0;
        int   steps  = 2000;
        for (int i = 1; i < points.size(); i++)
        {
            IldaPoint a = points.get(i - 1);
            IldaPoint b = points.get(i);
            if (b.isBlanked())
            {
                continue;
            }
            int outside = 0;
            for (int step = 0; step < steps; step++)
            {
                float t = (step + 0.5f) / steps;
                if (!region.contains(a.getX() + (b.getX() - a.getX()) * t, a.getY() + (b.getY() - a.getY()) * t))
                {
                    outside++;
                }
            }
            length += distance(a, b) * outside / steps;
        }
        return length;
    }

}
