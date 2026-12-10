package be.cmbsoft.livecontrol.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.MidiTargets;
import be.cmbsoft.livecontrol.midi.MidiDeviceContainer;
import be.cmbsoft.livecontrol.midi.MidiDevices;
import be.cmbsoft.livecontrol.midi.MidiMapper;
import be.cmbsoft.livecontrol.midi.MidiMapping;
import be.cmbsoft.livecontrol.midi.MidiPreset;
import be.cmbsoft.livecontrol.midi.MidiPresets;
import cmbsoft.cgui.widgets.Scrollbar;
import processing.core.PConstants;

import static be.cmbsoft.livecontrol.LiveControl.error;

/**
 * The MIDI tab: on the left the last MIDI message that came in, the presets and buttons to save and clear the
 * mappings; on the right everything that can be mapped, with what it's mapped to and buttons to learn and clear it.
 * <p>
 * Draws itself and handles its own mouse input; call {@link #draw()} every frame the MIDI tab is shown.
 */
public class MidiMappingPanel
{
    private static final int LEFT          = 40;
    private static final int LEFT_WIDTH    = 400;
    private static final int TABLE_LEFT    = LEFT + LEFT_WIDTH + 40;
    private static final int RIGHT_MARGIN  = 40;
    private static final int TITLE_Y       = UIBuilder.SETTINGS_TOP - 70;
    private static final int TOP           = UIBuilder.SETTINGS_TOP - 20;
    private static final int BOTTOM_MARGIN = 20;
    private static final int ROW_HEIGHT    = 40;
    private static final int ROW_GAP       = 4;
    private static final int ROW_STEP      = ROW_HEIGHT + ROW_GAP;
    private static final int BUTTON_HEIGHT = 44;
    private static final int BUTTON_GAP    = 8;
    private static final int LEARN_WIDTH   = 96;
    private static final int CLEAR_WIDTH   = 80;
    private static final int PADDING       = 12;
    private static final int WARNING_COLOR = 0xFFDC7850;

    private final LiveControl         parent;
    private final MidiMapper          mapper;
    private final MidiTargets         targets;
    private final MidiDeviceContainer midi;
    private final Scrollbar           scrollbar;

    public MidiMappingPanel(LiveControl parent, MidiMapper mapper, MidiTargets targets, MidiDeviceContainer midi)
    {
        this.parent = parent;
        this.mapper = mapper;
        this.targets = targets;
        this.midi = midi;
        scrollbar = new Scrollbar(parent).setWheelStep(ROW_STEP * 2f);
    }

    private static boolean isInside(float px, float py, float x, float y, float w, float h)
    {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    public void mouseWheel(int count)
    {
        scrollbar.mouseWheel(count);
    }

    public void draw()
    {
        boolean clicked = parent.isMouseClicked();
        // Act after drawing, so nothing changes halfway through
        List<Runnable> actions = new ArrayList<>();
        drawLeft(clicked, actions);
        drawTable(clicked, actions);
        actions.forEach(Runnable::run);
    }

    private void drawLeft(boolean clicked, List<Runnable> actions)
    {
        UIConfig config = parent.getUiConfig();
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(32));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text("MIDI mapping", LEFT, TITLE_Y);

        float y = TOP;
        parent.fill(config.getFontColor(), 150);
        parent.textFont(parent.getFont(18));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Last message received", LEFT, y);
        y += 26;
        String last = mapper.getLastMessage();
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(20));
        parent.text(last == null ? "Nothing yet" : last, LEFT, y, LEFT_WIDTH, 56);
        y += 70;

        parent.textFont(parent.getFont(24));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Presets", LEFT, y);
        y += 36;
        for (MidiPreset preset : mapper.getPresets())
        {
            String label = preset.isBuiltIn() ? preset.getName() : preset.getName() + " (yours)";
            if (button(label, LEFT, y, LEFT_WIDTH, BUTTON_HEIGHT, clicked, false))
            {
                actions.add(() -> choosePresetDevice(preset));
            }
            y += BUTTON_HEIGHT + BUTTON_GAP;
        }
        y += 16;
        float half = (LEFT_WIDTH - BUTTON_GAP) / 2f;
        if (button("Save as preset...", LEFT, y, half, BUTTON_HEIGHT, clicked, false))
        {
            actions.add(this::chooseDeviceToSave);
        }
        if (button("Clear all...", LEFT + half + BUTTON_GAP, y, half, BUTTON_HEIGHT, clicked, false))
        {
            actions.add(this::confirmClearAll);
        }
        y += BUTTON_HEIGHT + 24;

        parent.fill(config.getFontColor(), 150);
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Click Learn next to something, then press or move a control on your MIDI device. "
                + "On the Play tab, right-click a matrix cell to learn it. Backspace cancels.\n\n"
                + "Presets replace the mappings of the device you apply them to. Your own presets are saved in "
                + MidiPresets.getPresetFolder().getAbsolutePath() + ".",
            LEFT, y, LEFT_WIDTH, Math.max(0, parent.height - BOTTOM_MARGIN - y));
    }

    private void drawTable(boolean clicked, List<Runnable> actions)
    {
        UIConfig config = parent.getUiConfig();
        int      width  = Math.max(400, parent.width - TABLE_LEFT - RIGHT_MARGIN);
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(32));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text("Controls", TABLE_LEFT, TITLE_Y);

        Map<String, List<MidiMapping>> byTarget = mapper.getMappingsByTarget();
        List<Row>                      rows     = new ArrayList<>();
        for (MidiTargets.Group group : targets.listTargets(byTarget.keySet()))
        {
            rows.add(new Row(group.title(), null));
            group.targets().forEach(target -> rows.add(new Row(targets.describe(target), target)));
        }

        int height = Math.max(ROW_HEIGHT, parent.height - BOTTOM_MARGIN - TOP);
        scrollbar.setViewport(TABLE_LEFT, TOP, width, height).setContentLength(rows.size() * ROW_STEP - ROW_GAP);
        scrollbar.update();
        int     rowWidth = (int) scrollbar.getContentWidth();
        boolean active   = clicked && scrollbar.isOver(parent.mouseX, parent.mouseY) && !scrollbar.isDragging();
        String  learning = mapper.getLearningTarget();

        parent.clip(TABLE_LEFT, TOP, width, height);
        for (int index = 0; index < rows.size(); index++)
        {
            float y = TOP + index * ROW_STEP - scrollbar.getOffset();
            if (y + ROW_HEIGHT < TOP || y >= TOP + height)
            {
                continue;
            }
            Row row = rows.get(index);
            if (row.target() == null)
            {
                parent.fill(config.getActiveColor());
                parent.textFont(parent.getFont(22));
                parent.textAlign(PConstants.LEFT, PConstants.BOTTOM);
                parent.text(row.label(), TABLE_LEFT, y + ROW_HEIGHT - 4);
                continue;
            }
            drawTargetRow(row, byTarget.getOrDefault(row.target(), List.of()), row.target().equals(learning), y,
                rowWidth, active, actions);
        }
        parent.noClip();
        scrollbar.display(parent.g);
    }

    private void drawTargetRow(Row row, List<MidiMapping> mappings, boolean learning, float y, int width,
        boolean clicked, List<Runnable> actions)
    {
        UIConfig config  = parent.getUiConfig();
        float    centreY = y + ROW_HEIGHT / 2f;
        parent.strokeWeight(learning ? 3 : 1);
        parent.stroke(learning ? config.getActiveColor() : config.getForegroundColor());
        parent.fill(config.getIdleColor());
        parent.rect(TABLE_LEFT, y, width, ROW_HEIGHT, 3);
        parent.strokeWeight(1);

        float right        = TABLE_LEFT + width - PADDING / 2f;
        float clearX       = right - CLEAR_WIDTH;
        float learnX       = clearX - BUTTON_GAP - LEARN_WIDTH;
        float buttonY      = y + 3;
        float buttonHeight = ROW_HEIGHT - 6;
        if (!mappings.isEmpty() && button("Clear", clearX, buttonY, CLEAR_WIDTH, buttonHeight, clicked, false))
        {
            actions.add(() -> mapper.clearTarget(row.target()));
        }
        if (button(learning ? "Cancel" : "Learn", learnX, buttonY, LEARN_WIDTH, buttonHeight, clicked, learning))
        {
            actions.add(learning ? mapper::cancelLearning : () -> parent.learnMidi(row.target()));
        }

        float labelWidth = Math.min(320, (learnX - TABLE_LEFT) * 0.4f);
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(18));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text(fit(row.label(), labelWidth - PADDING), TABLE_LEFT + PADDING, centreY);

        float  bindingX = TABLE_LEFT + labelWidth + PADDING;
        String binding;
        if (learning)
        {
            parent.fill(WARNING_COLOR);
            binding = "Press or move a control...";
        }
        else
        {
            parent.fill(config.getFontColor(), mappings.isEmpty() ? 90 : 200);
            binding = mappings.isEmpty() ? "Not mapped"
                : mappings.stream().map(MidiMapping::describeControl).collect(Collectors.joining("; "));
        }
        parent.textFont(parent.getFont(16));
        parent.text(fit(binding, learnX - bindingX - PADDING), bindingX, centreY);
    }

    /**
     * Asks which device a preset is for (the ones it fits first), then applies it. A device that wasn't selected as
     * MIDI input yet is selected.
     */
    private void choosePresetDevice(MidiPreset preset)
    {
        List<String> inputs = new ArrayList<>(midi.getInputNames());
        inputs.sort((a, b) -> Boolean.compare(preset.matchLength(b) > 0, preset.matchLength(a) > 0));
        List<ChoiceModal.Option<String>> options = new ArrayList<>();
        for (String input : inputs)
        {
            String label = input;
            if (preset.matchLength(input) > 0)
            {
                label += "  (detected)";
            }
            else if (!midi.isInputSelected(input))
            {
                label += "  (not selected)";
            }
            options.add(new ChoiceModal.Option<>(label, input));
        }
        options.add(new ChoiceModal.Option<>("Any device", null));
        parent.showModal(new ChoiceModal<>("Apply " + preset.getName(),
            "Which MIDI input is it? The mappings of that device are replaced by those of the preset.", options,
            device ->
            {
                if (device != null && !midi.isInputSelected(device))
                {
                    midi.setInputSelected(device, true);
                }
                mapper.applyPreset(preset, device);
            }));
    }

    /**
     * Asks whose mappings to save (when there's a choice), then where.
     */
    private void chooseDeviceToSave()
    {
        List<String> devices = mapper.getMappedDevices();
        if (devices.isEmpty())
        {
            parent.showModal(new ConfirmationModal("Save as preset", "There are no mappings to save yet.", "OK",
                () ->
                {}));
            return;
        }
        if (devices.size() == 1)
        {
            chooseFileToSave(devices.getFirst());
            return;
        }
        List<ChoiceModal.Option<String>> options = new ArrayList<>();
        devices.forEach(device -> options.add(new ChoiceModal.Option<>(
            device == null ? "Any device" : MidiDevices.displayName(device), device)));
        parent.showModal(new ChoiceModal<>("Save as preset", "Save the mappings of which device?", options,
            this::chooseFileToSave));
    }

    private void chooseFileToSave(String device)
    {
        File folder = MidiPresets.getPresetFolder().getAbsoluteFile();
        if (!folder.isDirectory() && !folder.mkdirs())
        {
            error("Could not create the MIDI preset folder " + folder, new IllegalStateException());
        }
        String name = device == null ? "My preset" : MidiDevices.displayName(device);
        File initial = new File(folder, name.replaceAll("[\\\\/:*?\"<>|]", "_") + "."
            + MidiPresets.PRESET_EXTENSION);
        // The chooser calls back on the Swing thread
        FileChooser.save("Save MIDI preset", "MIDI preset", MidiPresets.PRESET_EXTENSION, initial,
            file -> parent.runOnDrawThread(() ->
            {
                String fileName = file.getName();
                int    dot      = fileName.lastIndexOf('.');
                try
                {
                    mapper.savePreset(dot > 0 ? fileName.substring(0, dot) : fileName, device, file);
                }
                catch (Exception exception)
                {
                    error("Could not save MIDI preset to " + file, exception);
                }
            }));
    }

    private void confirmClearAll()
    {
        parent.showModal(new ConfirmationModal("Clear MIDI mappings",
            "Remove all MIDI mappings, for all devices? Presets can bring them back.", "Clear", mapper::clearAll));
    }

    /**
     * A button drawn like the rest of the settings; returns whether it was clicked.
     */
    private boolean button(String label, float x, float y, float width, float height, boolean clicked,
        boolean highlighted)
    {
        UIConfig config = parent.getUiConfig();
        boolean  over   = isInside(parent.mouseX, parent.mouseY, x, y, width, height);
        parent.strokeWeight(highlighted ? 3 : 1);
        parent.stroke(over ? config.getMouseOverColor()
            : highlighted ? config.getActiveColor() : config.getForegroundColor());
        parent.fill(highlighted ? config.getForegroundColor() : config.getIdleColor());
        parent.rect(x, y, width, height, 3);
        parent.strokeWeight(1);
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(18));
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        parent.text(fit(label, width - 2 * PADDING), x + width / 2f, y + height / 2f);
        return over && clicked;
    }

    /**
     * Cuts text off with "..." so it fits in a width, in the current font.
     */
    private String fit(String text, float width)
    {
        if (parent.textWidth(text) <= width)
        {
            return text;
        }
        String ellipsis = "...";
        int    length   = text.length();
        while (length > 0 && parent.textWidth(text.substring(0, length) + ellipsis) > width)
        {
            length--;
        }
        return text.substring(0, length) + ellipsis;
    }

    private record Row(String label, String target) {}

}
