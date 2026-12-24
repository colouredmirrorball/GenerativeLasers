package be.cmbsoft.livecontrol.mapping;

/**
 * A position in the scene. The scene goes from -1 to 1 on both axes, Y up, like a laser frame; how wide it is
 * compared to how high is up to {@link MappingSettings#getSceneAspect()}. Mutable, so the editor can drag it.
 */
public class ScenePoint
{
    private float x;
    private float y;

    public ScenePoint()
    {
    }

    public ScenePoint(float x, float y)
    {
        this.x = x;
        this.y = y;
    }

    /**
     * x0, y0, x1, y1, ... of the points.
     */
    public static float[] flatten(java.util.List<ScenePoint> points)
    {
        float[] flat = new float[points.size() * 2];
        for (int i = 0; i < points.size(); i++)
        {
            flat[2 * i] = points.get(i).x;
            flat[2 * i + 1] = points.get(i).y;
        }
        return flat;
    }

    public float getX()
    {
        return x;
    }

    public void setX(float x)
    {
        this.x = x;
    }

    public float getY()
    {
        return y;
    }

    public void setY(float y)
    {
        this.y = y;
    }

    public void set(float x, float y)
    {
        this.x = x;
        this.y = y;
    }

    public ScenePoint copy()
    {
        return new ScenePoint(x, y);
    }

}
