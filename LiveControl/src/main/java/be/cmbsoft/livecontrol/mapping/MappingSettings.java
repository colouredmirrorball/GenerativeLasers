package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Everything about projection mapping that's saved with the settings: the scene, where every output lands in it, the
 * dark zones and the animation paths. See {@link ProjectionMapper}.
 */
public class MappingSettings
{
    public static final float DEFAULT_ASPECT = 16f / 9f;

    // How wide the scene is compared to how high; only for showing it and for distances along paths. Positions in the
    // scene always go from -1 to 1.
    private float                        sceneAspect       = DEFAULT_ASPECT;
    private BlendMode                    blendMode         = BlendMode.FEATHER;
    // For FEATHER: how far in from its edge a laser fades in, as a fraction of half its frame
    private float                        blendWidth        = 0.25f;
    // A photo of the venue to draw the scene on, null for none
    private String                       backgroundImage;
    private float                        backgroundOpacity = 0.6f;
    // By OutputManager id
    private Map<String, OutputPlacement> placements        = new LinkedHashMap<>();
    private List<DarkZone>               darkZones         = new ArrayList<>();
    private List<AnimationPath>          paths             = new ArrayList<>();

    public float getSceneAspect()
    {
        return sceneAspect;
    }

    public void setSceneAspect(float sceneAspect)
    {
        this.sceneAspect = Float.isFinite(sceneAspect) ? Math.clamp(sceneAspect, 0.25f, 4f) : DEFAULT_ASPECT;
    }

    public BlendMode getBlendMode()
    {
        return blendMode;
    }

    public void setBlendMode(BlendMode blendMode)
    {
        this.blendMode = blendMode == null ? BlendMode.FEATHER : blendMode;
    }

    public float getBlendWidth()
    {
        return blendWidth;
    }

    public void setBlendWidth(float blendWidth)
    {
        this.blendWidth = Float.isFinite(blendWidth) ? Math.clamp(blendWidth, 0.02f, 1f) : 0.25f;
    }

    public String getBackgroundImage()
    {
        return backgroundImage;
    }

    public void setBackgroundImage(String backgroundImage)
    {
        this.backgroundImage = backgroundImage == null || backgroundImage.isBlank() ? null : backgroundImage;
    }

    public float getBackgroundOpacity()
    {
        return backgroundOpacity;
    }

    public void setBackgroundOpacity(float backgroundOpacity)
    {
        this.backgroundOpacity = Float.isFinite(backgroundOpacity) ? Math.clamp(backgroundOpacity, 0f, 1f) : 0.6f;
    }

    public Map<String, OutputPlacement> getPlacements()
    {
        return placements;
    }

    public void setPlacements(Map<String, OutputPlacement> placements)
    {
        this.placements = new LinkedHashMap<>();
        if (placements != null)
        {
            placements.forEach((id, placement) ->
            {
                if (id != null && placement != null)
                {
                    this.placements.put(id, placement);
                }
            });
        }
    }

    public List<DarkZone> getDarkZones()
    {
        return darkZones;
    }

    public void setDarkZones(List<DarkZone> darkZones)
    {
        this.darkZones = darkZones == null ? new ArrayList<>()
            : new ArrayList<>(darkZones.stream().filter(Objects::nonNull).toList());
    }

    public List<AnimationPath> getPaths()
    {
        return paths;
    }

    public void setPaths(List<AnimationPath> paths)
    {
        this.paths = paths == null ? new ArrayList<>()
            : new ArrayList<>(paths.stream().filter(Objects::nonNull).toList());
    }

    /**
     * Takes over everything from other, e.g. to undo: the object stays the same, so everything holding on to it sees
     * the change. other shouldn't be used afterwards, it shares its lists with this.
     */
    public void copyFrom(MappingSettings other)
    {
        setSceneAspect(other.sceneAspect);
        setBlendMode(other.blendMode);
        setBlendWidth(other.blendWidth);
        setBackgroundImage(other.backgroundImage);
        setBackgroundOpacity(other.backgroundOpacity);
        setPlacements(other.placements);
        setDarkZones(other.darkZones);
        setPaths(other.paths);
    }

}
