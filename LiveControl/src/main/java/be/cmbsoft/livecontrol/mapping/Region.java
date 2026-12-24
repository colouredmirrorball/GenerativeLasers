package be.cmbsoft.livecontrol.mapping;

import java.util.List;

/**
 * An area of the plane, for clipping laser frames with {@link FrameClipper}: a polygon, or several put together.
 */
public interface Region
{
    Region EMPTY = new Region()
    {
        @Override
        public boolean contains(float x, float y)
        {
            return false;
        }

        @Override
        public void addCrossings(float ax, float ay, float bx, float by, Crossings out)
        {
            // No boundary
        }

        @Override
        public boolean isEmpty()
        {
            return true;
        }
    };

    /**
     * Everything that's in at least one of the regions.
     */
    static Region union(List<? extends Region> regions)
    {
        List<? extends Region> parts = regions.stream().filter(region -> !region.isEmpty()).toList();
        if (parts.isEmpty())
        {
            return EMPTY;
        }
        if (parts.size() == 1)
        {
            return parts.getFirst();
        }
        return new Region()
        {
            @Override
            public boolean contains(float x, float y)
            {
                for (Region part : parts)
                {
                    if (part.contains(x, y))
                    {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void addCrossings(float ax, float ay, float bx, float by, Crossings out)
            {
                for (Region part : parts)
                {
                    part.addCrossings(ax, ay, bx, by, out);
                }
            }
        };
    }

    /**
     * Whether the region has no area at all, so clipping against it can be skipped.
     */
    default boolean isEmpty()
    {
        return false;
    }

    /**
     * A polygon with the given corners (x0, y0, x1, y1, ...). It can be concave; a polygon that crosses itself
     * counts the parts that are covered an odd number of times as inside. Fewer than three corners make an empty
     * region.
     */
    static Region polygon(float[] corners)
    {
        return corners.length < 6 ? EMPTY : new Polygon(corners.clone());
    }

    /**
     * Everything except this region.
     */
    default Region complement()
    {
        Region inner = this;
        return new Region()
        {
            @Override
            public boolean contains(float x, float y)
            {
                return !inner.contains(x, y);
            }

            @Override
            public void addCrossings(float ax, float ay, float bx, float by, Crossings out)
            {
                inner.addCrossings(ax, ay, bx, by, out);
            }
        };
    }

    boolean contains(float x, float y);

    /**
     * Adds where the segment from a to b crosses the boundary of the region, as fractions of the way from a to b
     * (strictly between 0 and 1). Crossings may be added more than once or where the boundary is only touched: the
     * clipper decides what's inside by looking between them.
     */
    void addCrossings(float ax, float ay, float bx, float by, Crossings out);

    /**
     * A polygon region. See {@link Region#polygon(float[])}.
     */
    final class Polygon implements Region
    {
        private final float[] corners;
        private final int     count;
        // Bounding box, to skip segments that are nowhere near
        private final float   minX;
        private final float   minY;
        private final float   maxX;
        private final float   maxY;

        private Polygon(float[] corners)
        {
            this.corners = corners;
            count = corners.length / 2;
            float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
            for (int i = 0; i < count; i++)
            {
                x0 = Math.min(x0, corners[2 * i]);
                x1 = Math.max(x1, corners[2 * i]);
                y0 = Math.min(y0, corners[2 * i + 1]);
                y1 = Math.max(y1, corners[2 * i + 1]);
            }
            minX = x0;
            minY = y0;
            maxX = x1;
            maxY = y1;
        }

        @Override
        public boolean contains(float x, float y)
        {
            if (x < minX || x > maxX || y < minY || y > maxY)
            {
                return false;
            }
            // Even-odd ray casting to the right
            boolean inside = false;
            for (int i = 0, j = count - 1; i < count; j = i++)
            {
                float xi = corners[2 * i], yi = corners[2 * i + 1];
                float xj = corners[2 * j], yj = corners[2 * j + 1];
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi)
                {
                    inside = !inside;
                }
            }
            return inside;
        }

        @Override
        public void addCrossings(float ax, float ay, float bx, float by, Crossings out)
        {
            if (Math.max(ax, bx) < minX || Math.min(ax, bx) > maxX || Math.max(ay, by) < minY
                || Math.min(ay, by) > maxY)
            {
                return;
            }
            float dx = bx - ax;
            float dy = by - ay;
            for (int i = 0, j = count - 1; i < count; j = i++)
            {
                float cx          = corners[2 * j], cy = corners[2 * j + 1];
                float ex          = corners[2 * i] - cx, ey = corners[2 * i + 1] - cy;
                float denominator = dx * ey - dy * ex;
                if (Math.abs(denominator) < 1e-12f)
                {
                    // Parallel: touching along an edge doesn't change what's inside on either side
                    continue;
                }
                float t = ((cx - ax) * ey - (cy - ay) * ex) / denominator; // along a -> b
                float s = ((cx - ax) * dy - (cy - ay) * dx) / denominator; // along the edge
                if (t > 0 && t < 1 && s >= 0 && s <= 1)
                {
                    out.add(t);
                }
            }
        }

        /**
         * A copy of the corners, x0, y0, x1, y1, ...
         */
        public float[] getCorners()
        {
            return corners.clone();
        }

    }

    /**
     * A growable list of fractions along a segment, reused between segments so clipping doesn't make garbage.
     */
    final class Crossings
    {
        private float[] values = new float[16];
        private int     size;

        public void add(float t)
        {
            if (size == values.length)
            {
                values = java.util.Arrays.copyOf(values, size * 2);
            }
            values[size++] = t;
        }

        public void clear()
        {
            size = 0;
        }

        public int size()
        {
            return size;
        }

        public float get(int index)
        {
            return values[index];
        }

        public void sort()
        {
            java.util.Arrays.sort(values, 0, size);
        }

    }

}
