package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import be.cmbsoft.ilda.IldaPoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PathRendererTest
{
    @Test
    void aLineIsTheWholePath()
    {
        List<IldaPoint> points = render(path(AnimationPath.Mode.LINE), 1.3);
        assertTrue(points.getFirst().isBlanked());
        assertTrue(points.stream().skip(1).noneMatch(IldaPoint::isBlanked));
        assertOnPath(points);
        // It goes round the corner
        assertTrue(points.stream().anyMatch(p -> Math.abs(p.getX() - 0.5f) < 1e-4 && Math.abs(p.getY() + 0.5f) < 1e-4));
        assertEquals(2f, PathRenderer.length(path(AnimationPath.Mode.LINE), 1), 1e-4f);
    }

    private static List<IldaPoint> render(AnimationPath path, double beats)
    {
        List<IldaPoint> points = new ArrayList<>();
        PathRenderer.render(path, beats, 1, points);
        return points;
    }

    // An L: right along the bottom, then up
    private static AnimationPath path(AnimationPath.Mode mode)
    {
        AnimationPath path = new AnimationPath("Test", List.of(new ScenePoint(-0.5f, -0.5f),
            new ScenePoint(0.5f, -0.5f), new ScenePoint(0.5f, 0.5f)));
        path.setMode(mode);
        path.setBeatsPerLoop(4);
        path.setTail(0.25f);
        return path;
    }

    private static void assertOnPath(List<IldaPoint> points)
    {
        assertOnPath(points, false);
    }

    /**
     * Every point is on the L (or, closed, on the triangle it makes with its closing edge).
     */
    private static void assertOnPath(List<IldaPoint> points, boolean closed)
    {
        for (IldaPoint point : points)
        {
            float   x       = point.getX();
            float   y       = point.getY();
            boolean bottom  = Math.abs(y + 0.5f) < 1e-4f && x >= -0.5001f && x <= 0.5001f;
            boolean side    = Math.abs(x - 0.5f) < 1e-4f && y >= -0.5001f && y <= 0.5001f;
            boolean closing = closed && Math.abs(x - y) < 1e-4f && x >= -0.5001f && x <= 0.5001f;
            assertTrue(bottom || side || closing, "Not on the path: " + x + ", " + y);
        }
    }

    @Test
    void aCometStaysOnThePathAndIsBrightestAtItsHead()
    {
        AnimationPath path = path(AnimationPath.Mode.COMET);
        for (double beats = 0; beats < 8; beats += 0.37)
        {
            List<IldaPoint> points = render(path, beats);
            assertOnPath(points);
            List<IldaPoint> lit = points.stream().filter(p -> !p.isBlanked()).toList();
            for (int i = 1; i < lit.size(); i++)
            {
                assertTrue((lit.get(i).getColour() >> 8 & 0xFF) >= (lit.get(i - 1).getColour() >> 8 & 0xFF),
                    "fades towards the tail at beat " + beats);
            }
        }
    }

    @Test
    void theCometMovesForwardWithTheBeat()
    {
        AnimationPath path = path(AnimationPath.Mode.COMET);
        // The head is the last point; along the L, further means x + y gets bigger
        float early = progress(render(path, 1).getLast());
        float later = progress(render(path, 2).getLast());
        assertTrue(later > early, early + " then " + later);
    }

    private static float progress(IldaPoint point)
    {
        return point.getX() + point.getY();
    }

    @Test
    void reversedItMovesBackward()
    {
        AnimationPath path = path(AnimationPath.Mode.COMET);
        path.setReverse(true);
        float early = progress(render(path, 1).getLast());
        float later = progress(render(path, 2).getLast());
        assertTrue(later < early, early + " then " + later);
    }

    @Test
    void pingPongComesBack()
    {
        AnimationPath path = path(AnimationPath.Mode.COMET);
        path.setPingPong(true);
        // Second loop (beats 4 to 8) goes backwards
        float early = progress(render(path, 5).getLast());
        float later = progress(render(path, 6).getLast());
        assertTrue(later < early, early + " then " + later);
    }

    @Test
    void drawingGrowsThenShrinks()
    {
        AnimationPath path = path(AnimationPath.Mode.DRAW);
        assertTrue(litLength(render(path, 0.5)) < litLength(render(path, 1.5)));
        assertTrue(litLength(render(path, 2.5)) > litLength(render(path, 3.5)));
    }

    private static float litLength(List<IldaPoint> points)
    {
        float length = 0;
        for (int i = 1; i < points.size(); i++)
        {
            if (!points.get(i).isBlanked())
            {
                length += Math.hypot(points.get(i).getX() - points.get(i - 1).getX(),
                    points.get(i).getY() - points.get(i - 1).getY());
            }
        }
        return length;
    }

    @Test
    void dashesAreSeparatePieces()
    {
        AnimationPath path = path(AnimationPath.Mode.DASHES);
        path.setRunners(3);
        path.setTail(0.1f);
        List<IldaPoint> points = render(path, 0.7);
        assertOnPath(points);
        assertTrue(points.stream().filter(IldaPoint::isBlanked).count() >= 3);
    }

    @Test
    void aPathWithOnePointDrawsNothing()
    {
        AnimationPath path = new AnimationPath("Dot", List.of(new ScenePoint(0, 0)));
        assertTrue(render(path, 1).isEmpty());
    }

    @Test
    void aClosedCometWrapsAround()
    {
        AnimationPath path = path(AnimationPath.Mode.COMET);
        path.setClosed(true);
        for (double beats = 0; beats < 4; beats += 0.1)
        {
            List<IldaPoint> points = render(path, beats);
            assertFalse(points.isEmpty());
            assertOnPath(points, true);
        }
    }

}
