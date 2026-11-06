package be.cmbsoft.livecontrol.sources;

import java.util.Optional;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ildaviewer.IldaFrameWrapper;
import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.oscillabstract.Oscillabstract;
import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.ildaviewer.oscillabstract.elements.ExternalOutput;

import static be.cmbsoft.livecontrol.sources.EmptySource.EMPTY_FRAME;

public class OscillabstractSource extends Source
{

    private final Oscillabstract   oscillabstract;
    private       IldaFrameWrapper frame;

    public OscillabstractSource(ProgramState state, Oscillabstract oscillabstract)
    {
        ExternalOutput externalOutput = new ExternalOutput(state).setOutput(f -> this.frame = f).initialise();
        Workspace workspace = new Workspace();
        workspace.getElements().add(externalOutput);
        workspace.setName("Workspace " + oscillabstract.getWorkspaces().size());
        oscillabstract.registerWorkspace(workspace);
        this.oscillabstract = oscillabstract;
    }

    @Override
    public IldaFrame getFrame()
    {
        // A copy: the frame is still Oscilloutput's, which keeps showing it in its preview
        return Optional.ofNullable(oscillabstract)
            .map(Oscillabstract::getCurrentFrame)
                       .map(IldaFrameWrapper::clone)
            .map(IldaFrameWrapper::getInternalFrame)
            .orElse(EMPTY_FRAME);
    }

    @Override
    public void update()
    {
        //oscillabstract is updated externally
    }

    public void loadWorkspace(Workspace workspace)
    {
        oscillabstract.registerWorkspace(workspace);
    }

    public Workspace getWorkspace()
    {
        return oscillabstract.getActiveWorkspace();
    }

}
