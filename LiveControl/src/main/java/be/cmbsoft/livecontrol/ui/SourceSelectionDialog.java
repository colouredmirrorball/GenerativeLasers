package be.cmbsoft.livecontrol.ui;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.SourceWrapper;
import be.cmbsoft.livecontrol.sources.AudioEffectsSourceWrapper;
import be.cmbsoft.livecontrol.sources.BeamSourceWrapper;
import be.cmbsoft.livecontrol.sources.EmptySourceWrapper;
import be.cmbsoft.livecontrol.sources.IldaFolderPlayerSourceWrapper;
import be.cmbsoft.livecontrol.sources.OscillabstractSourceWrapper;
import be.cmbsoft.livecontrol.sources.ScenePathsSourceWrapper;
import processing.core.PVector;


public class SourceSelectionDialog extends SelectionDialog<SourceSelectionDialog.SourceType>
{

    public SourceSelectionDialog(LiveControl parent) {
        super(parent, List.of(SourceType.values()));

        gui.addButton("Edit")
            .setPosition(relative((x, y) -> new PVector(
                x + panelWidth() - PADDING - 2 * BUTTON_WIDTH - BUTTON_GAP, buttonY(y))))
            .setSize(BUTTON_WIDTH, BUTTON_HEIGHT)
            .setFontSize(28)
            .setInfoText("Edit the current source")
            .addVisibility(ignored -> currentEditable)
            .setPressAction(this::editCurrent);
    }

    private int row;
    private boolean currentEditable;

    public void open(int row) {
        this.row = row;
        SourceWrapper current = parent.getLaserMatrix().getSource(row);
        currentEditable = current.isEditable();
        openWith(SourceType.of(current).orElse(null));
    }

    @Override
    protected void onSelect(SourceType type)
    {
        parent.replaceSource(row, type);
    }

    @Override
    protected String title()
    {
        return "Select source for row " + (row + 1);
    }

    public enum SourceType implements SelectionOption
    {
        ILDA_FOLDER("ildafolder", "ILDA folder", IldaFolderPlayerSourceWrapper.class),
        AUDIO("audio", "Audio", AudioEffectsSourceWrapper.class),
        BEAMS("beams", "Beams", BeamSourceWrapper.class),
        OSCILLABSTRACT("oscillabstract", "Oscillabstract", OscillabstractSourceWrapper.class),
        SCENE_PATHS("scenepaths", "Scene paths", ScenePathsSourceWrapper.class),
        EMPTY("empty", "Empty", EmptySourceWrapper.class);

        private final String icon;
        private final String label;
        private final Class<? extends SourceWrapper> wrapperClass;

        SourceType(String icon, String label, Class<? extends SourceWrapper> wrapperClass) {
            this.icon = icon;
            this.label = label;
            this.wrapperClass = wrapperClass;
        }

        public static Optional<SourceType> of(SourceWrapper wrapper) {
            return Arrays.stream(values())
                .filter(type -> type.wrapperClass.isInstance(wrapper))
                .findFirst();
        }

        @Override
        public String getIcon()
        {
            return icon;
        }

        @Override
        public String getLabel() {
            return label;
        }
    }

    private void editCurrent() {
        close();
        parent.getLaserMatrix().getSource(row).edit();
    }

}
