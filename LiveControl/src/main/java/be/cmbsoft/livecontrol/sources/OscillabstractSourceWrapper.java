package be.cmbsoft.livecontrol.sources;

import java.util.ArrayList;
import java.util.List;

import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.SourceWrapper;
import be.cmbsoft.livecontrol.settings.SourceSettings;

/**
 * A matrix row playing Oscillabstract workspaces. It owns one or more workspaces (previous/next switch between
 * them) and plays the output of the current one. The workspaces must be registered with LiveControl's
 * Oscillabstract instance, so they're updated and can be edited; LiveControl takes care of that when it creates
 * this wrapper.
 */
public class OscillabstractSourceWrapper extends SourceWrapper
{
    public record OscillabstractSourceSettings(List<Workspace> workspaces) implements SourceSettings
    {
    }

    private final List<Workspace> workspaces = new ArrayList<>();
    private final LiveControl     parent;
    private       int             position   = 0;

    /**
     * @param workspaces at least one workspace, already registered with the Oscillabstract instance
     */
    public OscillabstractSourceWrapper(LiveControl parent, List<Workspace> workspaces)
    {
        if (workspaces.isEmpty())
        {
            throw new IllegalArgumentException("An Oscillabstract source needs at least one workspace");
        }
        this.parent = parent;
        this.workspaces.addAll(workspaces);
        setSource(new OscillabstractSource(getCurrentWorkspace()));
    }

    public Workspace getCurrentWorkspace()
    {
        return workspaces.get(position);
    }

    public boolean usesWorkspace(Workspace workspace)
    {
        return workspaces.contains(workspace);
    }

    public int getWorkspaceCount()
    {
        return workspaces.size();
    }

    /**
     * Drops a workspace (it's being deleted). When it was the one playing, another of this source's workspaces plays
     * instead.
     *
     * @return false when no workspace is left: the source can't play anything anymore and should be replaced
     */
    public boolean removeWorkspace(Workspace workspace)
    {
        int index = workspaces.indexOf(workspace);
        if (index < 0)
        {
            return true;
        }
        workspaces.remove(index);
        if (workspaces.isEmpty())
        {
            return false;
        }
        if (position > index || position >= workspaces.size())
        {
            position = Math.max(0, position - 1);
        }
        setSource(new OscillabstractSource(getCurrentWorkspace()));
        return true;
    }

    @Override
    public void mouseClicked()
    {
        edit();
    }

    @Override
    public SourceSettings getSettings()
    {
        return new OscillabstractSourceSettings(new ArrayList<>(workspaces));
    }

    @Override
    protected Source provideNextSource()
    {
        position++;
        if (position >= workspaces.size())
        {
            position = 0;
        }
        return new OscillabstractSource(getCurrentWorkspace());
    }

    @Override
    public boolean isEditable() {
        return true;
    }

    @Override
    protected Source providePreviousSource()
    {
        position--;
        if (position < 0)
        {
            position = workspaces.size() - 1;
        }
        return new OscillabstractSource(getCurrentWorkspace());
    }

    /**
     * Opens this source's current workspace in the Oscillabstract tab. Used both by the "Edit" button in the source
     * selection dialog and by clicking the source preview.
     */
    @Override
    protected void editImpl()
    {
        parent.showWorkspace(getCurrentWorkspace());
    }

}
