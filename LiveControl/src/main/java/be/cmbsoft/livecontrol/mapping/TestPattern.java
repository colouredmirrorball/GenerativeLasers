package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

import be.cmbsoft.ilda.IldaPoint;

/**
 * What an output can show instead of its content while it's being set up. Patterns that need to know where the output
 * is in the scene only work for mapped outputs; others get the {@link #GRID} instead.
 * <p>
 * Dark zones still apply to test patterns of mapped outputs: a test pattern is no reason to light up a window.
 */
public enum TestPattern
{
    /**
     * The frame's edge, a grid, a circle (to see whether it's stretched) and a red arrow in the upper left, to see
     * which way is up and whether the output is mirrored.
     */
    GRID("Grid", "Frame, grid, circle and an arrow in the upper left: shows orientation and mirroring", false),
    /**
     * The output's number, big, in its colour: which laser is which?
     */
    IDENTIFY("Identify", "The output's number in its colour, to tell the lasers apart", false),
    /**
     * Bars in the primary and secondary colours and a brightness ramp: checks colour balance and dimming.
     */
    COLOURS("Colours", "Colour bars and a brightness ramp: checks the colour balance and how well the laser dims",
        false),
    /**
     * The scene's grid as this output sees it. Where outputs overlap, their grids should land exactly on top of each
     * other: drag the corners until they do.
     */
    SCENE_GRID("Scene grid", "The scene grid as this output sees it: where outputs overlap, line their grids up",
        true),
    /**
     * The outlines of the dark zones (just outside them) and the animation paths, as this output sees them: they
     * should land on the windows, cornices, ... they belong to.
     */
    ZONES("Zones", "Outlines of the dark zones (just outside them) and the paths: they should land on the building",
        true),
    /**
     * Lines across the frame, as bright as the output's share of the scene there: shows the blend.
     */
    BLEND("Blend", "Lines as bright as this output's share of the scene: shows the cross-fade with other outputs",
        true);

    private static final int   WHITE            = 0xFFFFFF;
    private static final int   DIM              = 0x606060;
    private static final int   RED              = 0xFF0000;
    private static final int   GREEN            = 0x00FF00;
    private static final int   BLUE             = 0x0000FF;
    private static final int   CYAN             = 0x00C0FF;
    // Dark zone outlines are drawn this far outside the zone, in scene units, so the blanking leaves them alone
    private static final float ZONE_OUTLINE_GAP = 0.015f;
    // Which of the seven segments (top, upper right, lower right, bottom, lower left, upper left, middle) every digit
    // lights up
    private static final int[] DIGIT_SEGMENTS   = {0b0111111, 0b0000110, 0b1011011, 0b1001111, 0b1100110, 0b1101101,
        0b1111101, 0b0000111, 0b1111111, 0b1101111};

    private final String  label;
    private final String  description;
    private final boolean needsMapping;

    TestPattern(String label, String description, boolean needsMapping)
    {
        this.label = label;
        this.description = description;
        this.needsMapping = needsMapping;
    }

    /**
     * Clips a pattern made in scene coordinates to what the output covers, and maps it to the output's frame.
     */
    private static List<IldaPoint> toFrame(Strokes strokes, ProjectionMapper.Mapped mapped)
    {
        List<IldaPoint> inside = FrameClipper.blankInside(strokes.points, mapped.area().complement());
        return ProjectionMapper.mapPoints(inside, mapped.toLaser());
    }

    private static void grid(Strokes strokes)
    {
        strokes.polyline(new float[]{-1, 1, 1, 1, 1, -1, -1, -1}, true, WHITE);
        for (float at : new float[]{-0.5f, 0, 0.5f})
        {
            strokes.line(at, -1, at, 1, at == 0 ? GREEN : 0x008000);
            strokes.line(-1, at, 1, at, at == 0 ? GREEN : 0x008000);
        }
        float[] circle = new float[64];
        for (int i = 0; i < 32; i++)
        {
            double angle = Math.PI * 2 * i / 32;
            circle[2 * i] = (float) (Math.cos(angle) * 0.25);
            circle[2 * i + 1] = (float) (Math.sin(angle) * 0.25);
        }
        strokes.polyline(circle, true, BLUE);
        // An arrow pointing up, in the upper left
        strokes.polyline(new float[]{-0.85f, 0.6f, -0.75f, 0.85f, -0.65f, 0.6f, -0.85f, 0.6f}, false, RED);
        strokes.line(-0.75f, 0.6f, -0.75f, 0.3f, RED);
    }

    private static void identify(Strokes strokes, int number, int colour)
    {
        strokes.polyline(new float[]{-1, 1, 1, 1, 1, -1, -1, -1}, true, colour);
        String digits = Integer.toString(Math.max(0, number));
        float  height = 1.2f;
        float  width  = 0.6f;
        float  gap    = 0.25f;
        float  total  = digits.length() * width + (digits.length() - 1) * gap;
        float  left   = -total / 2;
        for (int i = 0; i < digits.length(); i++)
        {
            digit(strokes, digits.charAt(i) - '0', left + i * (width + gap), height / 2, width, height, colour);
        }
    }

    private static void digit(Strokes strokes, int digit, float left, float top, float width, float height,
        int colour)
    {
        int   segments = DIGIT_SEGMENTS[digit];
        float right    = left + width;
        float middle   = top - height / 2;
        float bottom   = top - height;
        float[][] lines = {{left, top, right, top}, {right, top, right, middle}, {right, middle, right, bottom},
            {left, bottom, right, bottom}, {left, middle, left, bottom}, {left, top, left, middle},
            {left, middle, right, middle}};
        for (int segment = 0; segment < 7; segment++)
        {
            if ((segments & (1 << segment)) != 0)
            {
                float[] line = lines[segment];
                strokes.line(line[0], line[1], line[2], line[3], colour);
            }
        }
    }

    private static void colours(Strokes strokes)
    {
        strokes.polyline(new float[]{-1, 1, 1, 1, 1, -1, -1, -1}, true, DIM);
        int[] bars = {RED, GREEN, BLUE, 0xFFFF00, 0x00FFFF, 0xFF00FF, WHITE};
        for (int i = 0; i < bars.length; i++)
        {
            float y = 0.75f - i * 0.2f;
            strokes.line(-0.8f, y, 0.8f, y, bars[i]);
        }
        // A ramp from off to full white, in 16 steps
        int steps = 16;
        strokes.lead(-0.8f, -0.75f);
        for (int step = 1; step <= steps; step++)
        {
            int level = Math.round(255f * step / steps);
            strokes.lit(-0.8f + 1.6f * step / steps, -0.75f, (level << 16) | (level << 8) | level);
        }
    }

    private static void sceneGrid(Strokes strokes)
    {
        for (int k = 0; k <= 8; k++)
        {
            float at     = -1 + k * 0.25f;
            int   colour = k == 4 || k == 0 || k == 8 ? WHITE : CYAN;
            strokes.line(at, -1, at, 1, colour);
            strokes.line(-1, at, 1, at, colour);
        }
    }

    private static void zones(Strokes strokes, MappingSettings settings, ProjectionMapper.Mapped mapped)
    {
        // The output's own edge, dimmed
        strokes.polyline(mapped.placement().getFlatCorners(), true, DIM);
        for (DarkZone zone : settings.getDarkZones())
        {
            if (!zone.isEnabled() || zone.getPoints().size() < 3)
            {
                continue;
            }
            Region           region = zone.toRegion();
            List<ScenePoint> points = zone.getPoints();
            for (int i = 0; i < points.size(); i++)
            {
                ScenePoint a      = points.get(i);
                ScenePoint b      = points.get((i + 1) % points.size());
                float      dx     = b.getX() - a.getX();
                float      dy     = b.getY() - a.getY();
                float      length = (float) Math.sqrt(dx * dx + dy * dy);
                if (length < 1e-5f)
                {
                    continue;
                }
                float nx = -dy / length;
                float ny = dx / length;
                float mx = (a.getX() + b.getX()) / 2;
                float my = (a.getY() + b.getY()) / 2;
                if (region.contains(mx + nx * ZONE_OUTLINE_GAP, my + ny * ZONE_OUTLINE_GAP))
                {
                    nx = -nx;
                    ny = -ny;
                }
                float ox = nx * ZONE_OUTLINE_GAP;
                float oy = ny * ZONE_OUTLINE_GAP;
                strokes.line(a.getX() + ox, a.getY() + oy, b.getX() + ox, b.getY() + oy, 0xFF3000);
            }
        }
        for (AnimationPath path : settings.getPaths())
        {
            if (path.isEnabled() && path.getPoints().size() >= 2)
            {
                strokes.polyline(ScenePoint.flatten(path.getPoints()), path.isClosed(), path.getColour());
            }
        }
    }

    private static void blend(Strokes strokes, ProjectionMapper mapper, ProjectionMapper.Mapped mapped)
    {
        float[] scene = new float[2];
        int     steps = 40;
        for (int line = 0; line < 9; line++)
        {
            float at = -0.9f + line * 0.225f;
            for (boolean horizontal : new boolean[]{true, false})
            {
                for (int step = 0; step <= steps; step++)
                {
                    float along = -1 + 2f * step / steps;
                    float x     = horizontal ? along : at;
                    float y     = horizontal ? at : along;
                    float share = mapped.toScene().apply(x, y, scene) ? mapper.weightAt(mapped, scene[0], scene[1])
                        : 0;
                    int level = Math.round(255 * share);
                    if (step == 0)
                    {
                        strokes.lead(x, y);
                    }
                    else
                    {
                        strokes.lit(x, y, (level << 16) | (level << 8) | level);
                    }
                }
            }
        }
    }

    public String getLabel()
    {
        return label;
    }

    public String getDescription()
    {
        return description;
    }

    /**
     * Whether it only works for an output that's mapped into the scene.
     */
    public boolean needsMapping()
    {
        return needsMapping;
    }

    /**
     * The pattern for an output, in its own frame coordinates (-1 to 1, Y up).
     *
     * @param number the output's number, from 1
     * @param colour the output's colour, 0xRRGGBB
     * @param mapped where the output is in the scene, null when it isn't mapped
     */
    public List<IldaPoint> generate(ProjectionMapper mapper, int number, int colour, ProjectionMapper.Mapped mapped)
    {
        if (needsMapping && mapped == null)
        {
            return GRID.generate(mapper, number, colour, null);
        }
        Strokes strokes = new Strokes();
        switch (this)
        {
            case GRID -> grid(strokes);
            case IDENTIFY -> identify(strokes, number, colour);
            case COLOURS -> colours(strokes);
            case SCENE_GRID ->
            {
                sceneGrid(strokes);
                return toFrame(strokes, mapped);
            }
            case ZONES ->
            {
                zones(strokes, mapper.getSettings(), mapped);
                return toFrame(strokes, mapped);
            }
            case BLEND -> blend(strokes, mapper, mapped);
        }
        return strokes.points;
    }

    /**
     * Collects lines as laser points: every line starts with a blanked point.
     */
    static final class Strokes
    {
        final List<IldaPoint> points = new ArrayList<>();

        void line(float x0, float y0, float x1, float y1, int colour)
        {
            lead(x0, y0);
            lit(x0, y0, colour);
            lit(x1, y1, colour);
        }

        void lead(float x, float y)
        {
            points.add(new IldaPoint(x, y, 0, 0, 0, 0, true));
        }

        void lit(float x, float y, int colour)
        {
            points.add(new IldaPoint(x, y, 0, (colour >> 16) & 0xFF, (colour >> 8) & 0xFF, colour & 0xFF, false));
        }

        void polyline(float[] xy, boolean closed, int colour)
        {
            if (xy.length < 4)
            {
                return;
            }
            lead(xy[0], xy[1]);
            for (int i = 0; i < xy.length / 2; i++)
            {
                lit(xy[2 * i], xy[2 * i + 1], colour);
            }
            if (closed)
            {
                lit(xy[0], xy[1], colour);
            }
        }

    }

}
