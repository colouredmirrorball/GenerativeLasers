package be.cmbsoft.livecontrol.mapping;

/**
 * A projective transformation of the plane (a 3x3 matrix), the kind that maps a laser's square frame to the
 * quadrilateral it covers in the scene when it shines at a surface at an angle. Straight lines stay straight lines,
 * which is what makes it possible to clip lines in one space and map only their end points to the other.
 * <p>
 * Immutable.
 */
public final class Homography
{
    /**
     * The corners of a laser's frame, in the order {@link OutputPlacement} keeps its corners in: upper left, upper
     * right, lower right, lower left, Y up.
     */
    public static final float[] FRAME_CORNERS = {-1, 1, 1, 1, 1, -1, -1, -1};

    public static final Homography IDENTITY = new Homography(new double[]{1, 0, 0, 0, 1, 0, 0, 0, 1});

    // Points this close to the line at infinity can't be mapped
    private static final double MIN_W = 1e-9;

    // Row major
    private final double[] m;

    private Homography(double[] m)
    {
        this.m = m;
    }

    /**
     * The transformation from a laser's frame ({@link #FRAME_CORNERS}) to the quadrilateral with the given corners
     * (upper left, upper right, lower right, lower left: 8 values). Null when the corners don't make a quadrilateral.
     */
    public static Homography fromFrame(float[] corners)
    {
        return between(FRAME_CORNERS, corners);
    }

    /**
     * The transformation that maps the four source points to the four destination points, each given as x0, y0, x1,
     * y1, ... (8 values). Null when there is none, e.g. when three of the points are on one line.
     */
    public static Homography between(float[] source, float[] destination)
    {
        // Solve the 8 unknowns h0..h7 (h8 = 1) of
        //   u = (h0 x + h1 y + h2) / (h6 x + h7 y + 1)
        //   v = (h3 x + h4 y + h5) / (h6 x + h7 y + 1)
        double[][] a = new double[8][9];
        for (int i = 0; i < 4; i++)
        {
            double x = source[2 * i];
            double y = source[2 * i + 1];
            double u = destination[2 * i];
            double v = destination[2 * i + 1];
            a[2 * i] = new double[]{x, y, 1, 0, 0, 0, -u * x, -u * y, u};
            a[2 * i + 1] = new double[]{0, 0, 0, x, y, 1, -v * x, -v * y, v};
        }
        double[] h = solve(a);
        if (h == null)
        {
            return null;
        }
        Homography homography = new Homography(new double[]{h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7], 1});
        // The equations can have a solution that squashes the plane onto a line (e.g. three corners on one line):
        // that's no use, it can't be undone
        return Math.abs(homography.determinant()) < 1e-9 ? null : homography;
    }

    /**
     * Gaussian elimination with partial pivoting on an augmented n x (n + 1) matrix, which is overwritten.
     */
    private static double[] solve(double[][] a)
    {
        int n = a.length;
        for (int column = 0; column < n; column++)
        {
            int pivot = column;
            for (int row = column + 1; row < n; row++)
            {
                if (Math.abs(a[row][column]) > Math.abs(a[pivot][column]))
                {
                    pivot = row;
                }
            }
            if (Math.abs(a[pivot][column]) < 1e-12)
            {
                return null;
            }
            double[] swap = a[column];
            a[column] = a[pivot];
            a[pivot] = swap;
            for (int row = column + 1; row < n; row++)
            {
                double factor = a[row][column] / a[column][column];
                for (int k = column; k <= n; k++)
                {
                    a[row][k] -= factor * a[column][k];
                }
            }
        }
        double[] x = new double[n];
        for (int row = n - 1; row >= 0; row--)
        {
            double sum = a[row][n];
            for (int k = row + 1; k < n; k++)
            {
                sum -= a[row][k] * x[k];
            }
            x[row] = sum / a[row][row];
        }
        return x;
    }

    private double determinant()
    {
        return m[0] * (m[4] * m[8] - m[5] * m[7]) + m[1] * (m[5] * m[6] - m[3] * m[8])
            + m[2] * (m[3] * m[7] - m[4] * m[6]);
    }

    /**
     * The transformation that undoes this one, null when it can't be undone.
     */
    public Homography inverse()
    {
        double a           = m[0], b = m[1], c = m[2];
        double d           = m[3], e = m[4], f = m[5];
        double g           = m[6], h = m[7], i = m[8];
        double ei          = e * i - f * h;
        double fg          = f * g - d * i;
        double dh          = d * h - e * g;
        double determinant = a * ei + b * fg + c * dh;
        if (Math.abs(determinant) < 1e-12)
        {
            return null;
        }
        double s = 1 / determinant;
        return new Homography(new double[]{
            ei * s, (c * h - b * i) * s, (b * f - c * e) * s,
            fg * s, (a * i - c * g) * s, (c * d - a * f) * s,
            dh * s, (b * g - a * h) * s, (a * e - b * d) * s});
    }

    /**
     * Maps a point. Writes x and y to out[0] and out[1].
     *
     * @return false when the point maps to infinity or behind it (then out is left alone)
     */
    public boolean apply(float x, float y, float[] out)
    {
        double w = m[6] * x + m[7] * y + m[8];
        if (w < MIN_W)
        {
            return false;
        }
        out[0] = (float) ((m[0] * x + m[1] * y + m[2]) / w);
        out[1] = (float) ((m[3] * x + m[4] * y + m[5]) / w);
        return true;
    }

}
