package be.cmbsoft.livecontrol.sources;

import java.util.Optional;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ildaviewer.IldaFrameWrapper;
import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.ildaviewer.oscillabstract.elements.Oscilloutput;

import static be.cmbsoft.livecontrol.sources.EmptySource.EMPTY_FRAME;

/**
 * Plays the output of one Oscillabstract workspace. The workspace keeps running whether or not it's shown in the
 * Oscillabstract tab (LiveControl updates all workspaces every frame).
 */
public class OscillabstractSource extends Source
{

    private final Workspace workspace;

    public OscillabstractSource(Workspace workspace)
    {
        this.workspace = workspace;
    }

    @Override
    public IldaFrame getFrame()
    {
        return Optional.ofNullable(workspace.getOutput())
                       .map(Oscilloutput::getCurrentOutputFrame)
                       .map(IldaFrameWrapper::clone)
                       .map(IldaFrameWrapper::getInternalFrame)
                       .orElse(EMPTY_FRAME);
    }

    @Override
    public void update()
    {
        //oscillabstract is updated externally
    }

    public Workspace getWorkspace()
    {
        return workspace;
    }

}
