package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.List;

/**
 * A route through the lit part of the scene that something travels along, in time with the beat: a comet running
 * along a cornice, a line drawing itself around a window, dashes marching up a column. The Scene paths source draws
 * them, see {@link PathRenderer}.
 */
public class AnimationPath
{
    public static final int[] BEAT_STEPS = {1, 2, 4, 8, 16, 32};
    private String           name         = "Path";
    private boolean          enabled      = true;
    private List<ScenePoint> points       = new ArrayList<>();
    private boolean          closed;
    // RGB, 0xRRGGBB
    private int              colour       = 0x00FF40;
    private Mode             mode         = Mode.COMET;
    // How many beats one trip along the path takes
    private int              beatsPerLoop = 4;
    // Length of a comet's tail or a dash, as a fraction of the path
    private float            tail         = 0.2f;
    // How many comets or dashes are on the path at once, spread out evenly
    private int              runners      = 1;
    // Go back and forth instead of starting over
    private boolean          pingPong;
    private boolean          reverse;
    public AnimationPath()
    {
    }

    public AnimationPath(String name, List<ScenePoint> points)
    {
        this.name = name;
        setPoints(points);
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name == null ? "Path" : name;
    }

    public boolean isEnabled()
    {
        return enabled;
    }

    public void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    public List<ScenePoint> getPoints()
    {
        return points;
    }

    public void setPoints(List<ScenePoint> points)
    {
        this.points = points == null ? new ArrayList<>() : new ArrayList<>(points.stream().filter(
            java.util.Objects::nonNull).toList());
    }

    /**
     * A closed path goes back from its last point to its first, and things travelling along it go round.
     */
    public boolean isClosed()
    {
        return closed;
    }

    public void setClosed(boolean closed)
    {
        this.closed = closed;
    }

    public int getColour()
    {
        return colour;
    }

    public void setColour(int colour)
    {
        this.colour = colour & 0xFFFFFF;
    }

    public Mode getMode()
    {
        return mode;
    }

    public void setMode(Mode mode)
    {
        this.mode = mode == null ? Mode.COMET : mode;
    }

    public int getBeatsPerLoop()
    {
        return beatsPerLoop;
    }

    public void setBeatsPerLoop(int beatsPerLoop)
    {
        this.beatsPerLoop = Math.clamp(beatsPerLoop, 1, 64);
    }

    public float getTail()
    {
        return tail;
    }

    public void setTail(float tail)
    {
        this.tail = Math.clamp(tail, 0.02f, 1f);
    }

    public int getRunners()
    {
        return runners;
    }

    public void setRunners(int runners)
    {
        this.runners = Math.clamp(runners, 1, 16);
    }

    public boolean isPingPong()
    {
        return pingPong;
    }

    public void setPingPong(boolean pingPong)
    {
        this.pingPong = pingPong;
    }

    public boolean isReverse()
    {
        return reverse;
    }

    public void setReverse(boolean reverse)
    {
        this.reverse = reverse;
    }

    /**
     * How the path is animated.
     */
    public enum Mode
    {
        /**
         * The whole path, all the time.
         */
        LINE("Line"),
        /**
         * A bright head with a fading tail running along the path.
         */
        COMET("Comet"),
        /**
         * The path draws itself, then erases itself from the start.
         */
        DRAW("Draw"),
        /**
         * Dashes marching along the path.
         */
        DASHES("Dashes"),
        /**
         * The whole path, flashing on every beat and fading out.
         */
        PULSE("Pulse");

        private final String label;

        Mode(String label)
        {
            this.label = label;
        }

        public String getLabel()
        {
            return label;
        }
    }

}
