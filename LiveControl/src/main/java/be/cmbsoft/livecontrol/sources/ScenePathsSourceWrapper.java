package be.cmbsoft.livecontrol.sources;

import java.util.ArrayList;
import java.util.List;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.SourceWrapper;
import be.cmbsoft.livecontrol.mapping.AnimationPath;
import be.cmbsoft.livecontrol.mapping.MappingSettings;
import be.cmbsoft.livecontrol.mapping.PathRenderer;
import be.cmbsoft.livecontrol.settings.SourceSettings;

/**
 * Plays the animation paths of the Mapping tab, in time with the beat. Its frames are in scene coordinates: patch the
 * row to the output slot the scene is in, so the paths land where they were drawn.
 * <p>
 * The arrows next to the row step through all enabled paths at once, then every path on its own.
 */
public class ScenePathsSourceWrapper extends SourceWrapper
{
    private final LiveControl parent;
    // -1 until the first next(): a new source starts with all paths
    private       int         position = -1;
    public ScenePathsSourceWrapper(LiveControl parent)
    {
        this.parent = parent;
        setSource(new PathsSource());
    }

    @Override
    public SourceSettings getSettings()
    {
        return new ScenePathsSettings(Math.max(0, position));
    }

    public ScenePathsSourceWrapper setSettings(ScenePathsSettings settings)
    {
        position = Math.max(0, settings.position());
        return this;
    }

    @Override
    protected Source provideNextSource()
    {
        position = (position + 1) % (paths().size() + 1);
        return new PathsSource();
    }

    private List<AnimationPath> paths()
    {
        return parent.getProjectionMapper().getSettings().getPaths();
    }

    @Override
    protected Source providePreviousSource()
    {
        int count = paths().size() + 1;
        position = (position - 1 + count) % count;
        return new PathsSource();
    }

    @Override
    public boolean isEditable()
    {
        return true;
    }

    @Override
    protected void editImpl()
    {
        parent.activateUITab(be.cmbsoft.livecontrol.ui.UIBuilder.Tab.MAPPING);
    }

    /**
     * @param position 0 for all enabled paths, otherwise the number of the path played on its own
     */
    public record ScenePathsSettings(int position) implements SourceSettings
    {
    }

    /**
     * Draws the paths the wrapper's position says, as they are now: paths edited in the Mapping tab change straight
     * away.
     */
    private class PathsSource extends Source
    {
        private IldaFrame frame = new IldaFrame();

        @Override
        public IldaFrame getFrame()
        {
            return frame;
        }

        @Override
        public void update()
        {
            MappingSettings     settings = parent.getProjectionMapper().getSettings();
            List<AnimationPath> paths    = settings.getPaths();
            double              beats    = parent.getBeatClock().getPosition();
            List<IldaPoint>     points   = new ArrayList<>();
            if (position <= 0)
            {
                PathRenderer.renderAll(paths, beats, settings.getSceneAspect(), points);
            }
            else if (position <= paths.size())
            {
                // On its own, it plays even when it's switched off for "all paths"
                PathRenderer.render(paths.get(position - 1), beats, settings.getSceneAspect(), points);
            }
            IldaFrame next = new IldaFrame();
            next.getPoints().addAll(points);
            frame = next;
        }

    }

}
