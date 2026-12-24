package be.cmbsoft.livecontrol.mapping;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomographyTest
{
    private static final float   EPSILON  = 1e-4f;
    // A frame seen at an angle: narrower at the top
    private static final float[] KEYSTONE = {-0.5f, 0.8f, 0.4f, 0.7f, 0.9f, -0.6f, -0.9f, -0.5f};

    @Test
    void theFrameOnItselfChangesNothing()
    {
        Homography identity = Homography.fromFrame(Homography.FRAME_CORNERS);
        assertNotNull(identity);
        float[] out = new float[2];
        assertTrue(identity.apply(0.3f, -0.7f, out));
        assertEquals(0.3f, out[0], EPSILON);
        assertEquals(-0.7f, out[1], EPSILON);
    }

    @Test
    void theFrameCornersLandOnTheQuadCorners()
    {
        Homography toScene = Homography.fromFrame(KEYSTONE);
        assertNotNull(toScene);
        float[] out = new float[2];
        for (int i = 0; i < 4; i++)
        {
            assertTrue(toScene.apply(Homography.FRAME_CORNERS[2 * i], Homography.FRAME_CORNERS[2 * i + 1], out));
            assertEquals(KEYSTONE[2 * i], out[0], EPSILON, "x of corner " + i);
            assertEquals(KEYSTONE[2 * i + 1], out[1], EPSILON, "y of corner " + i);
        }
    }

    @Test
    void theInverseGoesBack()
    {
        Homography toScene = Homography.fromFrame(KEYSTONE);
        Homography toLaser = toScene.inverse();
        assertNotNull(toLaser);
        float[] scene = new float[2];
        float[] back  = new float[2];
        for (float x = -1; x <= 1; x += 0.25f)
        {
            for (float y = -1; y <= 1; y += 0.25f)
            {
                assertTrue(toScene.apply(x, y, scene));
                assertTrue(toLaser.apply(scene[0], scene[1], back));
                assertEquals(x, back[0], EPSILON);
                assertEquals(y, back[1], EPSILON);
            }
        }
    }

    @Test
    void straightLinesStayStraight()
    {
        Homography toScene = Homography.fromFrame(KEYSTONE);
        float[]    a       = new float[2];
        float[]    b       = new float[2];
        float[]    c       = new float[2];
        toScene.apply(-1, -0.3f, a);
        toScene.apply(0.2f, 0.1f, b);
        toScene.apply(1, 0.3666667f, c);
        // a, b and c were on one line in the frame: the cross product of b - a and c - a is 0
        float cross = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        assertEquals(0, cross, EPSILON);
    }

    @Test
    void threeCornersOnOneLineMakeNoHomography()
    {
        assertNull(Homography.fromFrame(new float[]{-1, 0, 0, 0, 1, 0, 0, -1}));
    }

}
