package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import be.cmbsoft.ilda.IldaPoint;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Two outputs side by side that overlap in the middle of the scene, from x = -0.2 to 0.2.
 */
class BlendTest
{
    private final ProjectionMapper.Mapped       left  = output(1, -1, 0.2f);
    private final ProjectionMapper.Mapped       right = output(2, -0.2f, 1);
    private final List<ProjectionMapper.Mapped> both  = List.of(left, right);

    private static ProjectionMapper.Mapped output(int number, float left, float right)
    {
        OutputPlacement placement = new OutputPlacement();
        placement.setCorners(List.of(new ScenePoint(left, 1), new ScenePoint(right, 1), new ScenePoint(right, -1),
            new ScenePoint(left, -1)));
        placement.setMapped(true);
        return ProjectionMapper.createMapped("output" + number, number, placement);
    }

    @Test
    void featheredSharesAddUpToOneEverywhere()
    {
        MappingSettings settings = settings(BlendMode.FEATHER);
        for (float x = -0.99f; x < 1; x += 0.01f)
        {
            float sum = ProjectionMapper.weightAt(settings, left, both, x, 0.3f)
                + ProjectionMapper.weightAt(settings, right, both, x, 0.3f);
            assertEquals(1, sum, 1e-3f, "at x = " + x);
        }
        // Outside the overlap, an output has it all
        assertEquals(1, ProjectionMapper.weightAt(settings, left, both, -0.6f, 0), 1e-3f);
        assertEquals(0, ProjectionMapper.weightAt(settings, left, both, 0.6f, 0), 1e-3f);
        // In the middle of the overlap, they share equally
        assertEquals(0.5f, ProjectionMapper.weightAt(settings, left, both, 0, 0), 1e-3f);
    }

    private static MappingSettings settings(BlendMode mode)
    {
        MappingSettings settings = new MappingSettings();
        settings.setBlendMode(mode);
        settings.setBlendWidth(0.4f);
        return settings;
    }

    @Test
    void splitGivesEveryPointToOneOutput()
    {
        MappingSettings settings = settings(BlendMode.SPLIT);
        for (float x = -0.99f; x < 1; x += 0.01f)
        {
            float a = ProjectionMapper.weightAt(settings, left, both, x, 0.3f);
            float b = ProjectionMapper.weightAt(settings, right, both, x, 0.3f);
            assertEquals(1, a + b, 1e-6f, "at x = " + x);
            assertTrue(a == 0 || a == 1, "at x = " + x);
        }
    }

    @Test
    void additiveDrawsTheOverlapTwice()
    {
        MappingSettings settings = settings(BlendMode.ADDITIVE);
        assertEquals(1, ProjectionMapper.weightAt(settings, left, both, 0, 0), 1e-6f);
        assertEquals(1, ProjectionMapper.weightAt(settings, right, both, 0, 0), 1e-6f);
    }

    /**
     * A white line across the scene, sent through both outputs and measured back in the scene: together they're as
     * bright as one output everywhere along it.
     */
    @Test
    void aLineAcrossTheSeamKeepsItsBrightness()
    {
        MappingSettings settings = settings(BlendMode.FEATHER);
        List<IldaPoint> scene = List.of(new IldaPoint(-0.9f, 0.1f, 0, 0, 0, 0, true),
            new IldaPoint(-0.9f, 0.1f, 0, 255, 255, 255, false), new IldaPoint(0.9f, 0.1f, 0, 255, 255, 255, false));
        float[] brightness = new float[180];
        for (ProjectionMapper.Mapped output : both)
        {
            List<IldaPoint> frame = ProjectionMapper.sceneToFrame(settings, scene, output, both);
            List<IldaPoint> back  = ProjectionMapper.mapPoints(frame, output.toScene());
            accumulate(back, brightness);
        }
        for (int i = 2; i < brightness.length - 2; i++)
        {
            float x = -0.9f + 1.8f * (i + 0.5f) / brightness.length;
            assertEquals(255, brightness[i], 12, "brightness at x = " + x);
        }
    }

    /**
     * Adds the red level of the lit lines of a frame, sampled at bins along x from -0.9 to 0.9.
     */
    private static void accumulate(List<IldaPoint> points, float[] bins)
    {
        for (int i = 0; i < bins.length; i++)
        {
            float x = -0.9f + 1.8f * (i + 0.5f) / bins.length;
            for (int p = 1; p < points.size(); p++)
            {
                IldaPoint a  = points.get(p - 1);
                IldaPoint b  = points.get(p);
                float     lo = Math.min(a.getX(), b.getX());
                float     hi = Math.max(a.getX(), b.getX());
                if (!b.isBlanked() && x >= lo && x < hi)
                {
                    bins[i] += (b.getColour() >> 16) & 0xFF;
                }
            }
        }
    }

    @Test
    void sceneOutsideAnOutputIsNotSentToIt()
    {
        MappingSettings settings = settings(BlendMode.ADDITIVE);
        List<IldaPoint> scene = new ArrayList<>(List.of(new IldaPoint(0.5f, 0.5f, 0, 0, 0, 0, true),
            new IldaPoint(0.5f, 0.5f, 0, 255, 255, 255, false), new IldaPoint(0.9f, 0.5f, 0, 255, 255, 255, false)));
        List<IldaPoint> frame = ProjectionMapper.sceneToFrame(settings, scene, left, both);
        assertTrue(frame.stream().allMatch(IldaPoint::isBlanked));
    }

}
