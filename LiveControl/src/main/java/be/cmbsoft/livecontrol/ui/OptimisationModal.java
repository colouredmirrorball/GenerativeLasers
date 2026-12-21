package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.ildaviewer.modal.OptimisationSettingsModal;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.OutputManager;

/**
 * The optimisation settings of one output: how its frames are prepared for its scanners (ordering, point
 * reduction, interpolation, corner and end dwell points, and colour shift). Changes apply right away and are stored
 * in the settings. The settings UI itself is {@link OptimisationSettingsModal}; this adds what the settings cost.
 * Clipping isn't here: outputs always clip to the whole frame, see LaserOutputWrapper.
 */
public class OptimisationModal extends OptimisationSettingsModal
{
    private final OutputManager outputManager;
    private final String        outputId;

    public OptimisationModal(LiveControl parent, OutputManager outputManager, String outputId)
    {
        super("Optimisation: " + outputManager.getLabel(outputId),
            () -> outputManager.getOptimisationSettings(outputId),
            LaserOutputWrapper::defaultOptimisationSettings,
            () ->
            {
                outputManager.storeOptimisationSettings(outputId);
                parent.markSettingsChanged();
            });
        this.outputManager = outputManager;
        this.outputId = outputId;
    }

    @Override
    protected String getTitle()
    {
        // The label may change while the modal is open
        return "Optimisation: " + outputManager.getLabel(outputId);
    }

    /**
     * The points in the frame the output sent last, and the frame rate that leaves at the scan rate.
     */
    @Override
    protected String getFooterText()
    {
        LaserOutputWrapper output = outputManager.getOutput(outputId);
        if (output == null)
        {
            return null;
        }
        int    points = output.getWrappedOutput().getCurrentFramePointCount();
        String text   = "Points in the last frame: " + points;
        if (outputManager.isEtherdream(outputId) && points > 0)
        {
            int pps = outputManager.getPps(outputId);
            text += String.format("  (%.0f frames per second at %.1f kpps)", pps / (float) points, pps / 1000f);
        }
        return text;
    }

}
