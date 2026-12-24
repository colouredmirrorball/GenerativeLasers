package be.cmbsoft.livecontrol.mapping;

/**
 * What happens where mapped lasers overlap in the scene.
 */
public enum BlendMode
{
    /**
     * Every laser fades out towards its edges, so in an overlap they cross-fade and together are as bright as one:
     * a soft, invisible seam. Needs lasers with analog colour modulation to dim smoothly.
     */
    FEATHER("Feather"),
    /**
     * Every point is drawn by one laser only: the one it's furthest inside of. A hard seam, but full brightness,
     * which suits lasers that can only switch colours on and off.
     */
    SPLIT("Split"),
    /**
     * Every laser draws all of the scene it covers: overlaps are drawn twice, twice as bright. For mixing colours from
     * different lasers, or for a brighter area on purpose.
     */
    ADDITIVE("Additive");

    private final String label;

    BlendMode(String label)
    {
        this.label = label;
    }

    public String getLabel()
    {
        return label;
    }
}
