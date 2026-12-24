package be.cmbsoft.livecontrol;

import java.util.List;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.ilda.OptimisationSettings;
import be.cmbsoft.ilda.Optimiser;
import be.cmbsoft.laseroutput.LaserOutput;
import processing.core.PConstants;
import processing.core.PGraphics;

public class LaserOutputWrapper
{
    private final LaserOutput output;
    // Every output has its own: what a laser needs depends on its scanners
    private final Optimiser optimiser;
    private       IldaFrame   ildaFrame;
    private       PGraphics   renderer;

    public LaserOutputWrapper(LaserOutput output)
    {
        this(output, defaultOptimisationSettings());
    }

    public LaserOutputWrapper(LaserOutput output, OptimisationSettings optimisationSettings)
    {
        this.output = output;
        // Always clipped to the whole frame: where the frame ends up is set with the output's offset, size and
        // geometric correction instead
        optimisationSettings.setClippingEnabled(true).setClipBounds(new float[]{-1f, 1f, 1f, -1f});
        optimiser = new Optimiser(optimisationSettings);
    }

    /**
     * The settings outputs start out with, and go back to when they're reset: what all outputs used before they had
     * their own settings (point reduction didn't exist then, so it's off).
     */
    public static OptimisationSettings defaultOptimisationSettings()
    {
        return new OptimisationSettings().setBlankDwell(true)
                                         .setBlankDwellAmount(2)
                                         .setMaxDistLit(0.1f)
                                         .setMaxDistBlank(2);
    }

    /**
     * The optimisation settings of this output. Changes to them apply from the next frame on.
     */
    public OptimisationSettings getOptimisationSettings()
    {
        return optimiser.getSettings();
    }

    /**
     * Optimises a frame for this output, see {@link Optimiser#optimiseSegment(List)}: the list itself is changed.
     */
    public List<IldaPoint> optimise(List<IldaPoint> points)
    {
        return optimiser.optimiseSegment(points);
    }

    public void project(List<IldaPoint> ildaFrame)
    {
        this.ildaFrame = new IldaFrame();
        this.ildaFrame.getPoints().addAll(ildaFrame);
        output.project(ildaFrame);
    }

    public void display(LiveControl parent, int x, int y, int w, int h)
    {
        if (output.isConnected())
        {
            parent.fill(0, 255, 0);
        }
        else
        {
            parent.fill(255, 0, 0);
        }
        parent.rect(x - 2, y - 2, w + 4, h + 4);
        // Recreated when the requested size changes (the matrix scales its cells to the window)
        if (renderer == null || renderer.width != w || renderer.height != h)
        {
            renderer = parent.createGraphics(w, h, PConstants.P3D);
        }
        if (ildaFrame != null)
        {
            renderer.beginDraw();
            renderer.background(0);
            ildaFrame.renderFrame(renderer, true);
            renderer.endDraw();
            parent.image(renderer, x, y);
            parent.noStroke();
            parent.fill(parent.getGuiStrokeColor());
            parent.textAlign(PConstants.LEFT, PConstants.TOP);
            parent.textSize(12);
            parent.text(ildaFrame.getPointCount(), x, y + h + 10);
        }
    }

    /**
     * The points last sent to this output, before its own corrections (intensity, bounds, ...); null before the
     * first frame.
     */
    public List<IldaPoint> getLastPoints()
    {
        IldaFrame frame = ildaFrame;
        return frame == null ? null : frame.getPoints();
    }

    public LaserOutput getWrappedOutput()
    {
        return output;
    }

    public void halt()
    {
        output.halt();
    }

}
