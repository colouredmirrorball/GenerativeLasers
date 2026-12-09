package be.cmbsoft.livecontrol.fx;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.ildaviewer.IldaFrameWrapper;
import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.ildaviewer.oscillabstract.elements.ExternalInput;
import be.cmbsoft.ildaviewer.oscillabstract.elements.ExternalOutput;
import be.cmbsoft.livecontrol.LiveControl;
import processing.core.PConstants;
import processing.core.PGraphics;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * An effect that sends frames through an Oscillabstract workspace: the frame of a matrix row goes into the
 * workspace's {@link ExternalInput}, and whatever arrives at its {@link ExternalOutput} goes on to the next effect or
 * the outputs.
 * <p>
 * The workspace the user edits is the template. Every matrix row that goes through this effect gets its own copy of
 * it, so time-dependent elements and the frames of different rows don't get mixed up. A copy runs once per frame,
 * right when its row's frame comes in, and is made again from the template when the template changes (so it loses
 * its state, e.g. the phase of an oscillator). The template runs along with all other workspaces and gets the frame
 * of the first row that uses the effect, so it shows a live preview while it's edited.
 * <p>
 * Elements process their input when they update, so a frame needs one frame per element in the chain to come out.
 * A new copy is therefore run several times on its first frame, so its output isn't empty while the chain fills up.
 */
public class OscillabstractEffect extends Effect
{
    // How often (in frames) the template is checked for changes
    private static final int SYNC_INTERVAL = 10;
    private final Host                  host;
    private final Workspace             template;
    private final Map<Integer, RowCopy> copies = new HashMap<>();
    private       String                templateFingerprint;
    private       int                   framesUntilSync;
    private       boolean               templateFed;
    // Set when the template can't be copied or has no external input/output; frames then pass through unchanged
    // until the template changes
    private       boolean               broken;
    private       PGraphics             preview;
    public OscillabstractEffect(Host host, Workspace template)
    {
        this.host = host;
        this.template = template;
    }

    public Workspace getWorkspace()
    {
        return template;
    }

    @Override
    public List<IldaPoint> apply(List<IldaPoint> points)
    {
        // The matrix always passes the row (see apply(int, List)); without one, there's no copy to use
        return points;
    }

    @Override
    public List<IldaPoint> apply(int row, List<IldaPoint> points)
    {
        IldaFrameWrapper frame = toFrame(points);
        if (!templateFed)
        {
            findInput(template).ifPresent(input -> input.setFrame(frame));
            templateFed = true;
        }
        RowCopy copy = getCopy(row);
        if (copy == null)
        {
            return points;
        }
        copy.input.setFrame(frame);
        // A new copy has nothing in its chain yet: the frame would take a run per element to reach the output, and
        // until then the row would output nothing (a dark flash every time the effect is switched on). So a new
        // copy runs until the frame has had time to get through every element.
        int runs = copy.primed ? 1 : Math.max(1, copy.workspace.getElements().size());
        for (int run = 0; run < runs; run++)
        {
            host.processWorkspace(copy.workspace);
        }
        copy.primed = true;
        copy.used = true;
        return toPoints(copy.output.getFrame());
    }

    @Override
    public void update(ProgramState state)
    {
        // The template preview shows nothing when no row came through during the previous frame
        if (!templateFed)
        {
            findInput(template).ifPresent(input -> input.setFrame(null));
        }
        templateFed = false;

        // Copies of rows that stopped using the effect are dropped; they start over when the row comes back
        copies.values().removeIf(copy -> !copy.used);
        copies.values().forEach(copy -> copy.used = false);

        if (--framesUntilSync <= 0)
        {
            framesUntilSync = SYNC_INTERVAL;
            syncWithTemplate();
        }
    }

    @Override
    public void display(LiveControl parent, int x, int y, int w, int h)
    {
        // The template's output: what the first row through this effect looks like
        if (preview == null || preview.width != w || preview.height != h)
        {
            preview = parent.createGraphics(w, h, PConstants.P3D);
        }
        preview.beginDraw();
        preview.background(0);
        findOutput(template).map(ExternalOutput::getFrame)
                            .map(IldaFrameWrapper::getInternalFrame)
                            .ifPresent(frame -> frame.renderFrame(preview, true));
        preview.endDraw();
        parent.image(preview, x, y);
    }

    /**
     * Drops all copies when the template changed, so they're made again from the new version.
     */
    private void syncWithTemplate()
    {
        try
        {
            String fingerprint = host.fingerprint(template);
            if (!fingerprint.equals(templateFingerprint))
            {
                templateFingerprint = fingerprint;
                copies.clear();
                broken = false;
            }
        }
        catch (Exception e)
        {
            LiveControl.error("Could not check workspace " + template.getName() + " for changes", e);
        }
    }

    private static IldaFrameWrapper toFrame(List<IldaPoint> points)
    {
        IldaFrame frame = new IldaFrame();
        frame.getPoints().addAll(points);
        return new IldaFrameWrapper(frame);
    }

    private static Optional<ExternalInput> findInput(Workspace workspace)
    {
        return workspace.getElements()
                        .stream()
                        .filter(ExternalInput.class::isInstance)
                        .map(ExternalInput.class::cast)
                        .findFirst();
    }

    private RowCopy getCopy(int row)
    {
        RowCopy copy = copies.get(row);
        if (copy != null || broken)
        {
            return copy;
        }
        try
        {
            Workspace                workspace = host.copyWorkspace(template);
            Optional<ExternalInput>  input     = findInput(workspace);
            Optional<ExternalOutput> output    = findOutput(workspace);
            if (input.isEmpty() || output.isEmpty())
            {
                log("Workspace " + template.getName() + " has no external input or output, passing frames through");
                broken = true;
                return null;
            }
            copy = new RowCopy(workspace, input.get(), output.get());
            copies.put(row, copy);
            return copy;
        }
        catch (Exception e)
        {
            LiveControl.error("Could not copy workspace " + template.getName() + ", passing frames through", e);
            broken = true;
            return null;
        }
    }

    private static List<IldaPoint> toPoints(IldaFrameWrapper frame)
    {
        if (frame == null || frame.getInternalFrame() == null)
        {
            return new ArrayList<>();
        }
        return new ArrayList<>(frame.getPoints());
    }

    private static Optional<ExternalOutput> findOutput(Workspace workspace)
    {
        return workspace.getElements()
                        .stream()
                        .filter(ExternalOutput.class::isInstance)
                        .map(ExternalOutput.class::cast)
                        .findFirst();
    }

    /**
     * What the effect needs from the program that runs it.
     */
    public interface Host
    {
        /**
         * Runs a workspace that isn't registered with Oscillabstract once, without mouse input.
         */
        void processWorkspace(Workspace workspace);

        /**
         * An independent copy of a workspace, ready to run.
         */
        Workspace copyWorkspace(Workspace workspace) throws Exception;

        /**
         * Something that changes whenever the workspace is edited (e.g. its JSON).
         */
        String fingerprint(Workspace workspace) throws Exception;

    }

    private static final class RowCopy
    {
        private final Workspace      workspace;
        private final ExternalInput  input;
        private final ExternalOutput output;
        private       boolean        used;
        // Set once the copy has run enough times to fill its chain, see apply(int, List)
        private boolean primed;

        private RowCopy(Workspace workspace, ExternalInput input, ExternalOutput output)
        {
            this.workspace = workspace;
            this.input = input;
            this.output = output;
        }
    }

}
