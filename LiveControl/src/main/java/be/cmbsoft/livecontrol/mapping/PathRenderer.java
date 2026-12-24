package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import be.cmbsoft.ilda.IldaPoint;

/**
 * Turns {@link AnimationPath}s into laser points, in scene coordinates, for a moment in the music: everything about
 * the animation follows from the beat position, so it stays in time with the BPM, also after a jump in tempo.
 */
public final class PathRenderer
{
    // A comet's tail fades smoothly: at least this many points along it
    private static final int GRADIENT_STEPS = 24;

    private PathRenderer()
    {
    }

    /**
     * Adds the points of all enabled paths at a beat position to out.
     */
    public static void renderAll(List<AnimationPath> paths, double beats, float aspect, List<IldaPoint> out)
    {
        for (AnimationPath path : paths)
        {
            if (path.isEnabled())
            {
                render(path, beats, aspect, out);
            }
        }
    }

    /**
     * Adds the points of a path at a beat position to out. Every lit piece starts with a blanked point.
     *
     * @param beats  the beat position, see {@link be.cmbsoft.livecontrol.beat.BeatClock#getPosition()}
     * @param aspect the scene's aspect ratio, so the animation moves at an even speed on screen
     */
    public static void render(AnimationPath path, double beats, float aspect, List<IldaPoint> out)
    {
        Geometry geometry = Geometry.of(path, aspect);
        if (geometry == null)
        {
            return;
        }
        float  length = geometry.length;
        double loops  = beats / path.getBeatsPerLoop();
        long   loop   = (long) Math.floor(loops);
        float  phase  = (float) (loops - loop);
        // Which way things move along the path this time round
        boolean backwards = path.isReverse() ^ (path.isPingPong() && (loop & 1) == 1);
        int     colour    = path.getColour();
        switch (path.getMode())
        {
            case LINE -> geometry.emit(0, length, backwards, u -> 1, colour, out);
            case PULSE ->
            {
                double beat       = beats - Math.floor(beats);
                double brightness = 0.1 + 0.9 * (1 - beat) * (1 - beat);
                geometry.emit(0, length, backwards, u -> brightness, colour, out);
            }
            case DRAW ->
            {
                if (phase < 0.5f)
                {
                    geometry.emit(0, 2 * phase * length, backwards, u -> 1, colour, out);
                }
                else
                {
                    geometry.emit((2 * phase - 1) * length, length, backwards, u -> 1, colour, out);
                }
            }
            case COMET ->
            {
                float tail = path.getTail() * length;
                for (int runner = 0; runner < path.getRunners(); runner++)
                {
                    float spread = fraction(phase + (float) runner / path.getRunners());
                    // An open path: the comet comes in at the start and its tail leaves at the end
                    float head  = geometry.closed ? spread * length : spread * (length + tail);
                    float start = head - tail;
                    DoubleUnaryOperator fade = u ->
                    {
                        double along = (u - start) / tail;
                        return along <= 0 ? 0 : along * along;
                    };
                    if (geometry.closed)
                    {
                        geometry.emit(start, head, backwards, fade, colour, out);
                    }
                    else
                    {
                        geometry.emit(Math.max(0, start), Math.min(length, head), backwards, fade, colour, out);
                    }
                }
            }
            case DASHES ->
            {
                // Never so long that dashes run into each other
                float dash = Math.min(path.getTail() * length, 0.85f * length / path.getRunners());
                for (int runner = 0; runner < path.getRunners(); runner++)
                {
                    float start = fraction(phase + (float) runner / path.getRunners()) * length;
                    if (geometry.closed || start + dash <= length)
                    {
                        geometry.emit(start, start + dash, backwards, u -> 1, colour, out);
                    }
                    else
                    {
                        // Runs off the end of an open path: carry on at the start
                        geometry.emit(start, length, backwards, u -> 1, colour, out);
                        geometry.emit(0, start + dash - length, backwards, u -> 1, colour, out);
                    }
                }
            }
        }
    }

    private static float fraction(float value)
    {
        return value - (float) Math.floor(value);
    }

    /**
     * The length of a path, in the same units as the scene's height (from -1 to 1 is 2). 0 for a path with fewer than
     * two points.
     */
    public static float length(AnimationPath path, float aspect)
    {
        Geometry geometry = Geometry.of(path, aspect);
        return geometry == null ? 0 : geometry.length;
    }

    /**
     * A path's points with the distance along it to every one of them.
     */
    private static final class Geometry
    {
        private final float[] xs;
        private final float[] ys;
        // Distance from the start to every point
        private final float[] along;
        private final float   length;
        private final boolean closed;

        private Geometry(float[] xs, float[] ys, float[] along, boolean closed)
        {
            this.xs = xs;
            this.ys = ys;
            this.along = along;
            this.length = along[along.length - 1];
            this.closed = closed;
        }

        static Geometry of(AnimationPath path, float aspect)
        {
            List<ScenePoint> points = path.getPoints();
            if (points.size() < 2)
            {
                return null;
            }
            boolean closed = path.isClosed() && points.size() >= 3;
            int     count  = points.size() + (closed ? 1 : 0);
            float[] xs     = new float[count];
            float[] ys     = new float[count];
            float[] along  = new float[count];
            for (int i = 0; i < count; i++)
            {
                ScenePoint point = points.get(i % points.size());
                xs[i] = point.getX();
                ys[i] = point.getY();
                if (i > 0)
                {
                    float dx = (xs[i] - xs[i - 1]) * aspect;
                    float dy = ys[i] - ys[i - 1];
                    along[i] = along[i - 1] + (float) Math.sqrt(dx * dx + dy * dy);
                }
            }
            return along[count - 1] < 1e-4f ? null : new Geometry(xs, ys, along, closed);
        }

        /**
         * Adds one lit piece, from from to to (distances along the path as it moves this time round; on a closed path
         * they may go past either end, and wrap around), with a brightness for every distance.
         */
        void emit(float from, float to, boolean backwards, DoubleUnaryOperator brightness, int colour,
            List<IldaPoint> out)
        {
            if (to - from < 1e-4f)
            {
                return;
            }
            List<Float> distances = new ArrayList<>();
            distances.add(from);
            distances.add(to);
            // Every corner on the way, so the piece follows the path exactly
            long firstLap = (long) Math.floor(from / length);
            long lastLap  = (long) Math.floor(to / length);
            for (long lap = firstLap; lap <= lastLap; lap++)
            {
                for (float corner : along)
                {
                    float distance = corner + lap * length;
                    // Moving backwards, the corners are mirrored: at length - corner
                    if (backwards)
                    {
                        distance = length - corner + lap * length;
                    }
                    if (distance > from && distance < to)
                    {
                        distances.add(distance);
                    }
                }
            }
            for (int step = 1; step < GRADIENT_STEPS; step++)
            {
                distances.add(from + (to - from) * step / GRADIENT_STEPS);
            }
            float[] sorted = new float[distances.size()];
            for (int i = 0; i < sorted.length; i++)
            {
                sorted[i] = distances.get(i);
            }
            Arrays.sort(sorted);

            float[] position = new float[2];
            boolean first    = true;
            float   last     = Float.NaN;
            for (float distance : sorted)
            {
                if (distance - last < 1e-5f)
                {
                    continue;
                }
                last = distance;
                float onPath = backwards ? length - distance : distance;
                positionAt(onPath, position);
                double light = Math.clamp(brightness.applyAsDouble(distance), 0, 1);
                if (first)
                {
                    out.add(new IldaPoint(position[0], position[1], 0, 0, 0, 0, true));
                    first = false;
                }
                out.add(new IldaPoint(position[0], position[1], 0, (int) (((colour >> 16) & 0xFF) * light),
                    (int) (((colour >> 8) & 0xFF) * light), (int) ((colour & 0xFF) * light), false));
            }
        }

        /**
         * The position at a distance along the path; on a closed path, distances wrap around.
         */
        void positionAt(float distance, float[] out)
        {
            float d = closed ? distance - (float) Math.floor(distance / length) * length
                : Math.clamp(distance, 0, length);
            int index = Arrays.binarySearch(along, d);
            if (index >= 0)
            {
                out[0] = xs[index];
                out[1] = ys[index];
                return;
            }
            int   next     = Math.min(-index - 1, along.length - 1);
            int   previous = Math.max(next - 1, 0);
            float span     = along[next] - along[previous];
            float t        = span <= 0 ? 0 : (d - along[previous]) / span;
            out[0] = xs[previous] + (xs[next] - xs[previous]) * t;
            out[1] = ys[previous] + (ys[next] - ys[previous]) * t;
        }

    }

}
