package be.cmbsoft.livecontrol;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.GridLayout;
import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import org.apache.commons.collections4.queue.CircularFifoQueue;
import org.jetbrains.annotations.NotNull;

import be.cmbsoft.ildaviewer.FileWrapper;
import be.cmbsoft.ildaviewer.IldaFrameWrapper;
import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import be.cmbsoft.ildaviewer.oscillabstract.Oscillabstract;
import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.ildaviewer.oscillabstract.WorkspaceEdit;
import be.cmbsoft.ildaviewer.oscillabstract.artnet.ArtNetHost;
import be.cmbsoft.ildaviewer.oscillabstract.artnet.ArtNetReceiver;
import be.cmbsoft.ildaviewer.oscillabstract.blender.BlenderReceiver;
import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;
import be.cmbsoft.ildaviewer.oscillabstract.osc.OscReceiver;
import be.cmbsoft.livecontrol.actions.FlashDisabledAction;
import be.cmbsoft.livecontrol.actions.FlashEnabledAction;
import be.cmbsoft.livecontrol.actions.ISimpleAction;
import be.cmbsoft.livecontrol.actions.RecordingAddedAction;
import be.cmbsoft.livecontrol.actions.ReplaceEffectAction;
import be.cmbsoft.livecontrol.actions.ReplaceSourceAction;
import be.cmbsoft.livecontrol.beat.BeatClock;
import be.cmbsoft.livecontrol.fx.Effect;
import be.cmbsoft.livecontrol.fx.EffectConfigurator;
import be.cmbsoft.livecontrol.fx.EffectConfiguratorContainer;
import be.cmbsoft.livecontrol.fx.EffectType;
import be.cmbsoft.livecontrol.fx.OscillabstractEffect;
import be.cmbsoft.livecontrol.fx.Parameter;
import be.cmbsoft.livecontrol.fx.TrivialEffect;
import be.cmbsoft.livecontrol.mapping.ProjectionMapper;
import be.cmbsoft.livecontrol.midi.LiveMidiHost;
import be.cmbsoft.livecontrol.midi.MidiDeviceContainer;
import be.cmbsoft.livecontrol.midi.MidiMapper;
import be.cmbsoft.livecontrol.settings.BeatSettings;
import be.cmbsoft.livecontrol.settings.MatrixRecording;
import be.cmbsoft.livecontrol.settings.Settings;
import be.cmbsoft.livecontrol.settings.SettingsLoader;
import be.cmbsoft.livecontrol.settings.SourceSettings;
import be.cmbsoft.livecontrol.settings.UnknownSourceSettings;
import be.cmbsoft.livecontrol.sources.AudioEffectsSourceWrapper;
import be.cmbsoft.livecontrol.sources.BeamSourceWrapper;
import be.cmbsoft.livecontrol.sources.EmptySourceWrapper;
import be.cmbsoft.livecontrol.sources.IldaFolderPlayerSourceWrapper;
import be.cmbsoft.livecontrol.sources.OscillabstractSourceWrapper;
import be.cmbsoft.livecontrol.sources.ScenePathsSourceWrapper;
import be.cmbsoft.livecontrol.sources.audio.AudioProcessor;
import be.cmbsoft.livecontrol.ui.AudioInputModal;
import be.cmbsoft.livecontrol.ui.BeatDetectionModal;
import be.cmbsoft.livecontrol.ui.BeatPanel;
import be.cmbsoft.livecontrol.ui.ConfirmationModal;
import be.cmbsoft.livecontrol.ui.EffectSelectionDialog;
import be.cmbsoft.livecontrol.ui.FileChooser;
import be.cmbsoft.livecontrol.ui.MappingPanel;
import be.cmbsoft.livecontrol.ui.MidiDevicesPanel;
import be.cmbsoft.livecontrol.ui.MidiMappingPanel;
import be.cmbsoft.livecontrol.ui.OutputAssignmentUI;
import be.cmbsoft.livecontrol.ui.OutputConfigurationPanel;
import be.cmbsoft.livecontrol.ui.RecordingsPanel;
import be.cmbsoft.livecontrol.ui.SourceSelectionDialog;
import be.cmbsoft.livecontrol.ui.TimeSignatureModal;
import be.cmbsoft.livecontrol.ui.UIBuilder;
import be.cmbsoft.livecontrol.ui.UIConfig;
import cmbsoft.cgui.actions.IAction;
import cmbsoft.cgui.actions.UndoableAction;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GUIContainer;
import cmbsoft.cgui.widgets.GuiButton;
import cmbsoft.cgui.widgets.GuiElement;
import cmbsoft.cgui.widgets.GuiLinearLayout;
import cmbsoft.cgui.widgets.GuiTabBar;
import cmbsoft.cgui.widgets.GuiToggle;
import com.fasterxml.jackson.databind.ObjectMapper;
import processing.core.PApplet;
import processing.core.PFont;
import processing.core.PGraphics;
import processing.core.PImage;
import processing.core.PShape;
import processing.core.PShapeSVG;
import processing.event.MouseEvent;
import sojamo.drop.DropEvent;
import sojamo.drop.SDrop;

import static be.cmbsoft.ildaviewer.IldaViewer.getDefaultSettings;
import static be.cmbsoft.ildaviewer.IldaViewer.initialiseState;
import static be.cmbsoft.livecontrol.ui.UIBuilder.buildUI;

public class LiveControl extends PApplet implements GUIContainer, EffectConfiguratorContainer
{

    // How many "modify source" buttons exist; at least one per matrix row
    private              int modifySourceButtons = 0;

    // Program control flow
    private final Settings                          settings;
    private final File                              settingsFile = new File("settings.json");
    // How long the settings have to stay the same after a change before they're saved, in milliseconds
    private static final int     SETTINGS_AUTOSAVE_DELAY = 1000;
    // Set by markSettingsChanged(), possibly from another thread
    private volatile     boolean settingsChanged;
    private volatile     int     settingsChangedAt;
    private final ObjectMapper                      objectMapper;
    // Runs the workspace copies of Oscillabstract effects, see OscillabstractEffect
    private final OscillabstractEffect.Host effectHost = new OscillabstractEffect.Host()
    {
        @Override
        public void processWorkspace(Workspace workspace)
        {
            boolean pressed = oscState.isMousePressed();
            oscState.setMousePressed(false);
            oscillabstract.processWorkspace(oscState, workspace);
            oscState.setMousePressed(pressed);
        }

        @Override
        public Workspace copyWorkspace(Workspace workspace) throws Exception
        {
            return objectMapper.readValue(objectMapper.writeValueAsString(workspace), Workspace.class)
                               .initialiseLoadedElements();
        }

        @Override
        public String fingerprint(Workspace workspace) throws Exception
        {
            return objectMapper.writeValueAsString(workspace);
        }
    };
    private final Map<Integer, PFont>               fonts        = new HashMap<>();
    private final CircularFifoQueue<UndoableAction> actions      = new CircularFifoQueue<>(128);
    private final List<UndoableAction>              redoList     = new ArrayList<>();

    // Laser processing
    private final OutputManager outputManager;
    // Between the matrix and the lasers: the scene, mapped outputs, dark zones and test patterns
    private final ProjectionMapper projectionMapper;
    private       MappingPanel     mappingPanel;
    private final Matrix                          matrix;
    private final MatrixRecorder  matrixRecorder;
    // One playback toggle per recording, made as recordings are added
    private       RecordingsPanel recordingsPanel;
    // The tempo: the BPM panel of the Play tab shows it, Oscillabstract follows it
    private final BeatClock beatClock;
    private       BeatPanel beatPanel;
    private MidiDevicesPanel midiDevicesPanel;
    // Read on the MIDI threads (see MidiTargets) while sources and effects register parameters on the draw thread
    private final Map<String, Parameter> parameterMap = new ConcurrentHashMap<>();
    private final MidiTargets            midiTargets;
    private final MidiDeviceContainer             midiContainer;
    private final MidiMapper             midiMapper;
    private       MidiMappingPanel       midiMappingPanel;
    // The flash mode toggle on the Play tab; MIDI and undo can change flash mode too, so it follows the matrix
    private       GuiToggle              flashToggle;
    private final ProgramState                    oscState;
    // OSC for Oscillabstract (External signal elements, scripts), see chooseOscPort()
    private final OscReceiver oscReceiver;
    private static final String         ALL_NETWORKS = "All networks";
    // Art-Net for Oscillabstract (External signal elements), see chooseArtNetNetwork()
    private final        ArtNetReceiver artNetReceiver;
    // Frames from Blender for Oscillabstract (Blender elements), on the port in the settings
    private final BlenderReceiver blenderReceiver;
    public        PGraphics                       previousIcon;
    public        PGraphics                       nextIcon;
    private Oscillabstract oscillabstract;
    private PGraphics      oscillabstractViewport;
    private final int            oscX       = 250;
    private final int            oscY       = 100;
    private int            oscWidth   = 500;
    private int            oscHeight  = 500;
    private final int            oscPadding = 10;

    //UI
    private GUI           gui;
    private GuiTabBar     tabBar;
    private int           prevWidth;
    private int           prevHeight;
    private boolean       mouseClicked  = false;
    private boolean       mouseReleased = false;
    private boolean       mouseDragged;
    private UIConfig      uiConfig;
    private UIBuilder.Tab activeTab     = UIBuilder.Tab.DEFAULT;

    // I/O
    private SDrop drop;
    private AudioProcessor  audioProcessor;
    private GuiLinearLayout workspaceButtons;
    // One button per workspace, made once and kept (in workspace order) in workspaceButtons. The new/delete buttons
    // above the list are made in UIBuilder.
    private final Map<Workspace, GuiButton> workspaceButtonMap = new LinkedHashMap<>();
    // Work handed over from other threads (e.g. file chooser callbacks), run at the start of the next frame
    private final Queue<Runnable> drawThreadTasks = new ConcurrentLinkedQueue<>();
    // Folder the "Load" file dialog of the frame selection modal opens in; set and read on the Swing thread
    private File lastIldaDirectory;
    private OutputAssignmentUI       outputAssignmentUI;
    private OutputConfigurationPanel outputConfigurationPanel;
    private SourceSelectionDialog sourceSelectionDialog;
    private EffectSelectionDialog effectSelectionDialog;
    // A modal opened by an Oscillabstract element, drawn on top of everything until it's closed
    private Modal oscModal;
    // Set when a modal closes while the mouse is pressed, until it's released: see isMousePressed()
    private boolean pressBlockedByModal;
    private boolean suppressNextClick;
    // Saved Oscillabstract workspaces: JSON, in files with their own extension
    private static final String WORKSPACE_EXTENSION        = "osc";
    private static final String WORKSPACE_FILE_DESCRIPTION = "Oscillabstract workspace";

    public LiveControl()
    {
        log("Hello there! This is Generative Lasers.");
        objectMapper = SettingsLoader.createMapper();
        // What's outdated in the file is left out, the rest is kept; see SettingsLoader
        SettingsLoader.Result loadResult = SettingsLoader.load(objectMapper, settingsFile);
        loadResult.problems().forEach(problem -> log("Settings: " + problem));
        if (loadResult.backup() != null)
        {
            log("Settings: the settings file as it was is backed up to " + loadResult.backup());
        }
        boolean settingsLoaded = loadResult.loaded();
        settings = loadResult.settings();
        removeDuplicateEtherdreamOutputs(settings);
        oscState = new ProgramState();
        oscState.setSettings(getDefaultSettings());
        // Defaults only for a fresh start (no settings file, or one that couldn't be read), so they never overwrite
        // saved settings. Applied here, before MIDI is set up from the settings.
        if (!settingsLoaded)
        {
            buildDefaultSettings();
        }

        // The matrix starts out empty: the saved sources need things that only exist once setup() has run (the
        // Oscillabstract instance, the audio processor, ...). setup() loads them, see loadSourcesFromSettings().
        // The outputs themselves are made in setup(), see OutputManager.loadFromSettings()
        outputManager = new OutputManager(settings);
        matrix = new Matrix(settings.getMatrixRows(), settings.getMatrixEffects(), settings.getMatrixOutputs(),
            outputManager::getSlotOutput);
        storeMatrixSize();

        matrixRecorder = new MatrixRecorder(matrix, settings.getMatrixRecordings(), this::markSettingsChanged);
        // The mapper decides what MIDI input does and lights up the controllers (see MidiMapper.updateFeedback())
        midiContainer = new MidiDeviceContainer();
        midiTargets = new MidiTargets(this);
        midiMapper = new MidiMapper(settings, midiContainer, midiTargets, drawThreadTasks::add,
            this::markSettingsChanged);
        // Oscillabstract (its External signal elements and scripts) gets all MIDI input too, and can send
        LiveMidiHost oscillabstractMidi = new LiveMidiHost(midiContainer, midiMapper);
        oscState.setMidi(oscillabstractMidi);
        midiContainer.setupMidi(settings, (device, input) ->
        {
            oscillabstractMidi.onMidi(device, input);
            // The MIDI tab maps notes and controllers only
            if (input.type() == MidiType.NOTE || input.type() == MidiType.CC)
            {
                midiMapper.onMidi(device, input);
            }
        });
        // And OSC: one UDP port for the whole program
        oscReceiver = new OscReceiver();
        oscReceiver.listen(settings.getOscInputPort());
        oscState.setOsc(oscReceiver);
        // And Art-Net, when it's switched on in the Settings tab
        artNetReceiver = new ArtNetReceiver();
        listenForArtNet();
        oscState.setArtNet(artNetReceiver);
        // And frames from Blender
        blenderReceiver = new BlenderReceiver();
        blenderReceiver.listen(settings.getBlenderInputPort());
        oscState.setBlender(blenderReceiver);
        // And the tempo clock
        beatClock = new BeatClock(settings.getBeat());
        oscState.setBeat(beatClock);
        // The matrix hands its output frames to the projection mapper, which sends them on to the lasers
        projectionMapper = new ProjectionMapper(settings.getMapping(), outputManager, objectMapper);
        matrix.setFrameRouter(projectionMapper::route);
    }

    public static void log(String what)
    {
        println(what);
    }

    public static void error(Exception exception)
    {
        exception.printStackTrace();
    }

    /**
     * Older versions added the default Etherdream output again on every start, so settings files can hold the same
     * alias many times. Keeps one entry per alias: the first one, with the bounds of the first duplicate that has
     * bounds if it has none itself. Entries without an alias are left alone.
     */
    private static void removeDuplicateEtherdreamOutputs(Settings settings)
    {
        Map<String, Settings.EtherdreamOutputSettings> kept = new HashMap<>();
        settings.getEtherdreamOutputs().removeIf(output ->
        {
            String alias = output.getAlias();
            if (alias == null)
            {
                return false;
            }
            Settings.EtherdreamOutputSettings first = kept.putIfAbsent(alias, output);
            if (first == null)
            {
                return false;
            }
            if (first.getBounds() == null && output.getBounds() != null)
            {
                first.setBounds(output.getBounds());
            }
            return true;
        });
    }

    private SourceWrapper getSourceWrapperFromSettings(Integer i)
    {
        List<SourceSettings> sources = settings.getSources();
        if (sources == null || sources.size() <= i)
        {
            return new EmptySourceWrapper();
        }
        SourceSettings sourceSettings = sources.get(i);
        return switch (sourceSettings)
        {
            case IldaFolderPlayerSourceWrapper.IldaFolderPlayerSettings ildaFolderPlayerSettings ->
                new IldaFolderPlayerSourceWrapper(new File(ildaFolderPlayerSettings.ildaFolder()), this);
            case AudioEffectsSourceWrapper.AudioEffectsSettings audioEffectsSettings -> new AudioEffectsSourceWrapper(
                this).setSettings(audioEffectsSettings);
            case BeamSourceWrapper.BeamSourceSettings beamSourceSettings -> new BeamSourceWrapper(this).setSettings(
                beamSourceSettings);
            case OscillabstractSourceWrapper.OscillabstractSourceSettings oscillabstractSourceSettings ->
                oscillabstractSourceFromSettings(oscillabstractSourceSettings);
            case ScenePathsSourceWrapper.ScenePathsSettings scenePathsSettings -> new ScenePathsSourceWrapper(
                this).setSettings(scenePathsSettings);
            case EmptySourceWrapper.EmptySourceSettings empty -> new EmptySourceWrapper();
            case UnknownSourceSettings unknown -> new EmptySourceWrapper();

            default -> throw new IllegalStateException("Unexpected value: " + sourceSettings);
        };
    }

    /**
     * Writes the matrix size back to the settings; the matrix clamps out-of-range values from the settings file.
     */
    private void storeMatrixSize()
    {
        settings.setMatrixRows(matrix.getRows());
        settings.setMatrixEffects(matrix.getEffects());
        settings.setMatrixOutputs(matrix.getOutputs());
    }

    public static void main(String[] passedArgs)
    {
        String[]    appletArgs  = new String[]{LiveControl.class.getPackageName()};
        LiveControl liveControl = new LiveControl();
        PApplet.runSketch(appletArgs, liveControl);
    }

    @Override
    public void newParameter(String name, Parameter parameter)
    {
        parameterMap.put(name, parameter);
    }

    private void buildDefaultSettings()
    {
        Settings.EtherdreamOutputSettings etherdreamOutputSettings = new Settings.EtherdreamOutputSettings();
        etherdreamOutputSettings.setAlias("D88039AAE23F");
        etherdreamOutputSettings.setIntensity(0.2f);
        settings.getEtherdreamOutputs().add(etherdreamOutputSettings);

        SourceSettings ildaSource = new IldaFolderPlayerSourceWrapper.IldaFolderPlayerSettings(
            "C:\\Users\\Florian\\ILDA\\Live");

        SourceSettings audioSource = new AudioEffectsSourceWrapper.AudioEffectsSettings(0);
        SourceSettings beamSource  = new BeamSourceWrapper.BeamSourceSettings(0);
        // No Oscillabstract source by default: that would need a workspace, and there are none to start with
        settings.setSources(new ArrayList<>(List.of(ildaSource, audioSource, beamSource)));

        // The MIDI mappings follow from the devices: the mapper applies their presets (see MidiMapper.migrate())
        settings.setMidiInputDevices(List.of("MIDIIN2 (Launchpad Pro)", "nanoKONTROL2"));
        settings.setMidiOutputDevices(List.of("MIDIOUT3 (Launchpad Pro)"));
    }

    /**
     * The parameter with that name, null if there's none (yet). Safe to call from any thread.
     */
    public Parameter getParameter(String name)
    {
        return parameterMap.get(name);
    }

    @Override
    public void settings()
    {
        size(1920, 1080, P3D);
    }

    /**
     * An Oscillabstract source with the workspaces from the settings. They are registered, so they run and can be
     * edited. A source without workspaces (shouldn't happen, but the file can be edited by hand) gets a new one.
     */
    private SourceWrapper oscillabstractSourceFromSettings(
        OscillabstractSourceWrapper.OscillabstractSourceSettings sourceSettings)
    {
        List<Workspace> workspaces = new ArrayList<>();
        Optional.ofNullable(sourceSettings.workspaces()).ifPresent(workspaces::addAll);
        workspaces.removeIf(Objects::isNull);
        workspaces.forEach(this::registerLoadedWorkspace);
        if (workspaces.isEmpty())
        {
            workspaces.add(createWorkspace(false));
        }
        refreshWorkspaceButtons();
        return new OscillabstractSourceWrapper(this, workspaces);
    }

    /**
     * Readies a workspace that was read from the settings and registers it, so it runs and can be edited. Names
     * identify workspaces in the list, so a missing or taken name is replaced.
     */
    private void registerLoadedWorkspace(Workspace workspace)
    {
        workspace.initialiseLoadedElements();
        if (workspace.getName() == null || workspaceNameTaken(workspace.getName()))
        {
            workspace.setName(freeWorkspaceName("Workspace "));
        }
        oscillabstract.registerWorkspace(workspace);
    }

    /**
     * The prefix followed by the lowest number (from the amount of workspaces + 1 up) that no workspace has yet.
     */
    private String freeWorkspaceName(String prefix)
    {
        int number = oscillabstract.getWorkspaces().size() + 1;
        while (workspaceNameTaken(prefix + number))
        {
            number++;
        }
        return prefix + number;
    }

    @Override
    public void setup()
    {
        surface.setResizable(true);

        drop = new SDrop(this);
        initialiseState(oscState, this, "Arial", drop);
        oscState.setModalHandler(this::showModal);
        // Used by the frame selection modal of Oscisources, which calls it on the draw thread
        oscState.setFrameCatalogHandler(new ProgramState.FrameCatalogHandler()
        {
            @Override
            public void chooseIldaFile(Consumer<File> onChosen)
            {
                FileChooser.open("Load an ILDA file", "ILDA files", "ild", lastIldaDirectory, file ->
                {
                    lastIldaDirectory = file.getParentFile();
                    onChosen.accept(file);
                });
            }

            @Override
            public void loadIldaFile(File file)
            {
                addOscillabstractFile(file);
            }

            @Override
            public void clearFrames()
            {
                clearOscillabstractFiles();
            }
        });
        // Drops arrive on the AWT thread, while the loaded frames are used on the draw thread
        oscState.registerDropHandler(event -> drawThreadTasks.add(() -> handleOscillabstractDrop(event)));
        // No workspaces to start with: they come from the Oscillabstract sources in the settings, or are made by the
        // user
        oscillabstract = new Oscillabstract();
        oscillabstract.setEditListener(edit -> recordAction(workspaceEditAction(edit)));
        // Keyboard and mouse for External signal elements, but not what's typed in a number box
        oscState.getUserInput().attach(this);
        oscState.getUserInput().setIgnoreKeys(() -> oscillabstract.isTyping());

        outputManager.loadFromSettings();

        audioProcessor = new AudioProcessor(this, settings.getAudioInputDevice());
        loadSourcesFromSettings();
        loadEffectsFromSettings();

        gui = new GUI(this);
        // UI

        uiConfig = new UIConfig(this);
        nextIcon = shapeToPGraphic(20, 20, 0, uiConfig.getForegroundColor(),
            loadIconShape("next").orElse(new PShape()));
        previousIcon = shapeToPGraphic(20, 20, 0, uiConfig.getForegroundColor(),
            loadIconShape("previous").orElse(new PShape()));
        tabBar = buildUI(gui, this);
        recordingsPanel = new RecordingsPanel(this);
        beatPanel = new BeatPanel(this, beatClock);
        midiDevicesPanel = new MidiDevicesPanel(this, midiContainer);
        midiMappingPanel = new MidiMappingPanel(this, midiMapper, midiTargets, midiContainer);
        outputAssignmentUI = new OutputAssignmentUI(gui, this, outputManager, UIBuilder.Tab.OUTPUTS.ordinal());
        outputConfigurationPanel = new OutputConfigurationPanel(gui, this, outputManager, outputAssignmentUI,
            UIBuilder.Tab.OUTPUTS.ordinal());
        mappingPanel = new MappingPanel(this, projectionMapper, outputManager);
        ensureModifySourceButtons();
        refreshWorkspaceButtons(); // The sources loaded above may have brought workspaces along
        sourceSelectionDialog = new SourceSelectionDialog(this);
        effectSelectionDialog = new EffectSelectionDialog(this);
        prevWidth = width;
        prevHeight = height;
        activateTab(UIBuilder.Tab.DEFAULT);
        matrix.enable(0, 4);
        sizeOscillabstractPanel();
        hint(ENABLE_DEPTH_TEST);
    }

    private void processLasers()
    {
        matrixRecorder.update(millis());
        matrix.update();
    }

    @Override
    public void mouseClicked() {
        if (suppressNextClick) {
            suppressNextClick = false;
            return;
        }
        this.mouseClicked = true;
        updateProgramState();
    }

    public List<String> getParameterNames()
    {
        return new ArrayList<>(parameterMap.keySet());
    }

    private void listenForArtNet()
    {
        if (settings.isArtNetEnabled())
        {
            artNetReceiver.listen(settings.getArtNetAddress(), ArtNetHost.PORT);
        }
        else
        {
            artNetReceiver.stop();
        }
    }

    /**
     * Saves the settings once they changed and then stayed the same for a moment, so a burst of changes (undoing a
     * few times in a row, ...) is written once. Runs on the draw thread, like the changes to what's saved.
     */
    private void autosaveSettings()
    {
        if (settingsChanged && millis() - settingsChangedAt >= SETTINGS_AUTOSAVE_DELAY)
        {
            saveSettings();
        }
    }

    private void saveSettings()
    {
        // Changes from here on need another save
        settingsChanged = false;
        try
        {
            settings.getSources().clear();
            settings.getSources().addAll(matrix.getSourceSettings());
            settings.setMatrixEffectTypes(matrix.getEffectTypes());
            List<Workspace> effectWorkspaces = new ArrayList<>();
            for (int column = 0; column < matrix.getEffects(); column++)
            {
                effectWorkspaces.add(matrix.getEffect(column) instanceof OscillabstractEffect effect
                    ? effect.getWorkspace() : null);
            }
            settings.setMatrixEffectWorkspaces(effectWorkspaces);
            // Write a temporary file and swap it in, so stopping the program in the middle of writing can't leave a
            // half-written settings file behind
            Path target    = settingsFile.toPath().toAbsolutePath();
            Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
            objectMapper.writeValue(temporary.toFile(), settings);
            try
            {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException e)
            {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            log("Persisted the settings");
        }
        catch (Exception e)
        {
            error(e);
            log("Could not write settings file...");
        }
    }

    /**
     * Stores what was recorded, plays it back and puts it on the undo stack.
     */
    public void stopRecording()
    {
        int index = matrixRecorder.stopRecording(millis());
        if (index >= 0)
        {
            recordAction(new RecordingAddedAction(this, index));
            log("Stored recording " + (index + 1));
        }
    }

    /**
     * Deletes a recording, see {@link be.cmbsoft.livecontrol.actions.DeleteRecordingAction}.
     *
     * @return the deleted recording, null when there was none at that index
     */
    public MatrixRecording removeRecording(int index)
    {
        MatrixRecording removed = matrixRecorder.delete(index);
        log("Deleted recording " + (index + 1));
        return removed;
    }

    /**
     * Puts a deleted recording back, see {@link be.cmbsoft.livecontrol.actions.DeleteRecordingAction}.
     */
    public void restoreRecording(int index, MatrixRecording recording)
    {
        matrixRecorder.restore(index, recording);
        log("Restored recording " + (index + 1));
    }

    public MatrixRecorder getMatrixRecorder()
    {
        return matrixRecorder;
    }

    @Override
    public void draw()
    {
        updateProgramState();
        Runnable task;
        while ((task = drawThreadTasks.poll()) != null) {
            task.run();
        }
        // Before Oscillabstract runs, so it sees the beat of this frame
        beatClock.update(audioProcessor.getSampleTap());
        autosaveSettings();
        // While a selection dialog is open, hide the click from everything underneath it
        boolean dialogClick = (sourceSelectionDialog.isOpen() || effectSelectionDialog.isOpen()) && mouseClicked;
        if (dialogClick || oscModal != null) {
            mouseClicked = false;
        }
        background(uiConfig.getBackgroundColor());
        if (prevWidth != width || prevHeight != height)
        {
            prevWidth = width;
            prevHeight = height;
            sizeOscillabstractPanel();
        }

        // On its own tab, drawOscillabstract() runs and draws the workspaces. Everywhere else they still have to run,
        // or Oscillabstract sources freeze in the matrix.
        if (activeTab != UIBuilder.Tab.OSCILLABSTRACT)
        {
            processOscillabstract();
        }
        processLasers();
        midiMapper.updateFeedback();
        flashToggle.setState(matrix.isFlashMode());

        switch (activeTab)
        {
            case DEFAULT -> drawDefault();
            case OUTPUTS -> drawOutputs();
            case MAPPING -> mappingPanel.draw();
            case OSCILLABSTRACT -> drawOscillabstract();
            case SETTINGS -> drawSettings();
            case MIDI -> midiMappingPanel.draw();
            case ABOUT -> drawAbout();
        }
        gui.update();
        // Only a click that happened while the dialog was already open reaches it; this keeps the click that opened
        // it from immediately counting as a click outside the panel.
        mouseClicked = dialogClick;
        sourceSelectionDialog.draw(g);
        effectSelectionDialog.draw(g);
        drawOscillabstractModal();
        drawMidiLearnBanner();
        mouseClicked = false;
        mouseReleased = false;
        mouseDragged = false;

        textFont(getFont(12));
        fill(255);
        text("FPS: " + (int) frameRate, width - 210, 10);
    }

    @Override
    public void mousePressed()
    {
        updateProgramState();
        suppressNextClick = false;

        if (activeTab == UIBuilder.Tab.DEFAULT && oscModal == null && !pressBlockedByModal)
        {
            beatPanel.mousePressed(eventTime(mouseEvent == null ? 0 : mouseEvent.getMillis()));
        }
        if (activeTab == UIBuilder.Tab.OSCILLABSTRACT && mouseInOscWorkspace() && oscModal == null)
        {
            try
            {
                oscillabstract.mousePressed(oscState);
            }
            catch (Exception e)
            {
                error("Error when processing mouse press in Oscillabstract workspace!", e);
            }
        }
    }

    private void drawOutputs()
    {
        outputAssignmentUI.refresh();
        outputConfigurationPanel.draw();
    }

    /**
     * While a MIDI control is being learned, says so at the bottom of the window, on every tab.
     */
    private void drawMidiLearnBanner()
    {
        String target = midiMapper.getLearningTarget();
        if (target == null)
        {
            return;
        }
        String message = "MIDI learn: press or move a control for \"" + midiTargets.describe(target)
            + "\". Backspace cancels.";
        textFont(getFont(22));
        float bannerWidth  = textWidth(message) + 40;
        float bannerHeight = 48;
        float x            = (width - bannerWidth) / 2;
        float y            = height - bannerHeight - 16;
        strokeWeight(2);
        stroke(uiConfig.getActiveColor());
        fill(uiConfig.getIdleColor());
        rect(x, y, bannerWidth, bannerHeight, 6);
        strokeWeight(1);
        fill(uiConfig.getFontColor());
        textAlign(CENTER, CENTER);
        text(message, width / 2f, y + bannerHeight / 2);
        textAlign(LEFT, BASELINE);
    }

    /**
     * Removes all frames that Oscisources can pick from. Oscisources keep the frames they already use.
     */
    private void clearOscillabstractFiles()
    {
        oscState.clearLoadedFrames();
        log("All Oscillabstract frames cleared.");
    }

    /**
     * An ILDA file or a folder with ILDA files was dropped on the Oscillabstract workspace: its frames become available
     * to Oscisources.
     */
    private void handleOscillabstractDrop(DropEvent event)
    {
        if (activeTab != UIBuilder.Tab.OSCILLABSTRACT || !event.isFile())
        {
            return;
        }
        File   dropped = event.file();
        File[] files   = dropped.isDirectory() ? dropped.listFiles() : new File[]{dropped};
        if (files == null)
        {
            return;
        }
        Arrays.sort(files); // listFiles() has no defined order, but the order of the frames matters
        for (File file : files)
        {
            addOscillabstractFile(file);
        }
    }

    /**
     * Makes the frames of an ILDA file available to Oscisources to pick from, for this session. Oscisources save which
     * files their own frames come from, so the files aren't remembered here. Files that are already loaded are skipped.
     */
    private void addOscillabstractFile(File file)
    {
        if (!file.isFile() || !file.getName().toLowerCase(Locale.ROOT).endsWith(".ild"))
        {
            return;
        }
        String path = file.getAbsolutePath();
        if (oscState.getLoadedFrames().stream().anyMatch(frame -> path.equals(frame.getSourceFile())))
        {
            log("Already loaded: " + path);
            return;
        }
        loadOscillabstractFile(file);
    }

    private void drawAbout()
    {

    }

    private boolean mouseInOscWorkspace()
    {
        return mouseX >= oscX && mouseX <= oscX + oscWidth && mouseY >= oscY && mouseY <= oscY + oscHeight;
    }

    public boolean isMouseOver(int x, int y, int x2, int y2)
    {
        return mouseX >= x && mouseX <= x2 && mouseY >= y && mouseY <= y2;
    }

    /**
     * Draws the modal an Oscillabstract element opened (e.g. a source's frame selection), on top of
     * everything else.
     */
    private void drawOscillabstractModal() {
        if (oscModal == null) {
            return;
        }
        oscModal.display(g, oscState, width, height);
        if (!oscModal.isOpen()) {
            oscModal = null;
            // The modal closes on the press; don't let the click that follows reach whatever is underneath, nor the
            // press itself, which would otherwise grab a slider under the mouse until the button is released
            suppressNextClick = mousePressed;
            pressBlockedByModal = mousePressed;
        }
    }

    public static void error(String s, Exception e)
    {
        println(s);
        error(e);
    }

    @Override
    public void mouseReleased()
    {
        this.mouseReleased = true;
        pressBlockedByModal = false;
        updateProgramState();
    }

    @Override
    public void mouseWheel(MouseEvent event)
    {
        if (oscModal instanceof AudioInputModal audioInputModal)
        {
            audioInputModal.mouseWheel(event.getCount());
        }
        if (oscModal == null)
        {
            // Scrolls lists under the mouse, like the workspace list
            gui.mouseWheel(event.getCount());
        }
        if (activeTab == UIBuilder.Tab.DEFAULT && oscModal == null)
        {
            recordingsPanel.mouseWheel(event.getCount());
            beatPanel.mouseWheel(event.getCount(), event.isShiftDown());
        }
        if (activeTab == UIBuilder.Tab.SETTINGS && oscModal == null)
        {
            midiDevicesPanel.mouseWheel(event.getCount());
        }
        if (activeTab == UIBuilder.Tab.MIDI && oscModal == null)
        {
            midiMappingPanel.mouseWheel(event.getCount());
        }
        if (activeTab == UIBuilder.Tab.MAPPING && oscModal == null)
        {
            mappingPanel.mouseWheel(event);
        }
        // Zoom the Oscillabstract workspace around the mouse
        if (activeTab == UIBuilder.Tab.OSCILLABSTRACT && mouseInOscWorkspace() && oscModal == null)
        {
            updateProgramState();
            oscillabstract.mouseWheel(oscState, event.getCount());
        }
    }

    @Override
    public void keyPressed()
    {
        if (key == ESC)
        {
            // ESC stays the emergency halt for the lasers; it closes the dialog on top of that
            closeSelectionDialogs();
            closeOscillabstractModal();
            midiMapper.cancelLearning();
            projectionMapper.stopAllTestPatterns();
            outputManager.haltAll();
            //TODO: maybe also consider disabling all active effects and sources
            key = 0;
        }
        else if (key == BACKSPACE && midiMapper.getLearningTarget() != null
            && (oscillabstract == null || !oscillabstract.isTyping()))
        {
            // Not Esc: that also halts the lasers
            midiMapper.cancelLearning();
        }
        else if (oscModal instanceof BeatDetectionModal beatModal && beatModal.isWaitingForKey())
        {
            beatModal.keyTyped(key);
        }
        else if (activeTab == UIBuilder.Tab.MAPPING && oscModal == null
            && mappingPanel.keyPressed(key, keyCode, keyEvent))
        {
            // Used by the Mapping tab: finishing a drawing, deleting, nudging
        }
        else if (isTapKey())
        {
            tapTempo(eventTime(keyEvent.getMillis()));
        }
        else if (isDeleteSelectionKey())
        {
            oscillabstract.deleteSelection();
        }
        else if (isNudgeKey())
        {
            nudgeSelection();
        }
        else if (isAlignShortcut())
        {
            alignSelection();
        }
        else
        {
            handleUndoShortcut();
        }
    }

    /**
     * Delete removes the elements selected in the Oscillabstract workspace, while it's shown.
     */
    private boolean isDeleteSelectionKey()
    {
        return key == DELETE && activeTab == UIBuilder.Tab.OSCILLABSTRACT && oscillabstract != null
            && oscModal == null && !oscillabstract.isTyping();
    }

    /**
     * Whether an arrow key was pressed that should nudge the elements selected in the Oscillabstract workspace: while
     * it's shown, without Ctrl, Alt or Cmd, and not while typing or with a modal open.
     */
    private boolean isNudgeKey()
    {
        if (key != CODED || (keyCode != UP && keyCode != DOWN && keyCode != LEFT && keyCode != RIGHT))
        {
            return false;
        }
        boolean modifierDown = keyEvent != null && (keyEvent.isControlDown() || keyEvent.isMetaDown()
            || keyEvent.isAltDown());
        return !modifierDown && activeTab == UIBuilder.Tab.OSCILLABSTRACT && oscillabstract != null
            && oscModal == null && !oscillabstract.isTyping();
    }

    /**
     * Moves the selected Oscillabstract elements one pixel on screen in the direction of the arrow key, ten with
     * Shift. Holding the key down repeats it; that is undone in one go.
     */
    private void nudgeSelection()
    {
        float step = (keyEvent != null && keyEvent.isShiftDown() ? 10 : 1) / oscillabstract.getZoom();
        float dx   = keyCode == LEFT ? -step : keyCode == RIGHT ? step : 0;
        float dy   = keyCode == UP ? -step : keyCode == DOWN ? step : 0;
        oscillabstract.nudgeSelection(dx, dy);
    }

    /**
     * Whether Alt is held (without Ctrl or Cmd) for an align or distribute shortcut in the Oscillabstract workspace,
     * see {@link #alignSelection()}. Not while typing or with a modal open.
     */
    private boolean isAlignShortcut()
    {
        return keyEvent != null && keyEvent.isAltDown() && !keyEvent.isControlDown() && !keyEvent.isMetaDown()
            && activeTab == UIBuilder.Tab.OSCILLABSTRACT && oscillabstract != null && oscModal == null
            && !oscillabstract.isTyping();
    }

    /**
     * Alt+arrow aligns the edges of the selected Oscillabstract elements on that side, Alt+Shift+H and Alt+Shift+V
     * line their centres up in a column or a row, Alt+H and Alt+V distribute them evenly horizontally or vertically.
     */
    private void alignSelection()
    {
        if (key == CODED)
        {
            switch (keyCode)
            {
                case LEFT -> oscillabstract.alignSelection(Oscillabstract.Alignment.LEFT);
                case RIGHT -> oscillabstract.alignSelection(Oscillabstract.Alignment.RIGHT);
                case UP -> oscillabstract.alignSelection(Oscillabstract.Alignment.TOP);
                case DOWN -> oscillabstract.alignSelection(Oscillabstract.Alignment.BOTTOM);
                default -> {}
            }
            return;
        }
        boolean centre = keyEvent.isShiftDown();
        switch (typedLetter())
        {
            case 'H' ->
            {
                if (centre) {oscillabstract.alignSelection(Oscillabstract.Alignment.HORIZONTAL_CENTRE);}
                else {oscillabstract.distributeSelection(Oscillabstract.Axis.HORIZONTAL);}
            }
            case 'V' ->
            {
                if (centre) {oscillabstract.alignSelection(Oscillabstract.Alignment.VERTICAL_CENTRE);}
                else {oscillabstract.distributeSelection(Oscillabstract.Axis.VERTICAL);}
            }
            default -> {}
        }
    }

    /**
     * Ctrl+Z undoes, Ctrl+Y and Ctrl+Shift+Z redo (Cmd instead of Ctrl on a Mac), Ctrl+A selects all elements in the
     * Oscillabstract workspace and Ctrl+C, Ctrl+X, Ctrl+V and Ctrl+D copy, cut, paste
     * and duplicate them. Not while a value is being typed in an Oscillabstract number box or a modal is open:
     * the keys are for them then.
     */
    private void handleUndoShortcut()
    {
        boolean shortcutDown = keyEvent != null && (keyEvent.isControlDown() || keyEvent.isMetaDown());
        if (!shortcutDown || oscModal != null || (oscillabstract != null && oscillabstract.isTyping()))
        {
            return;
        }
        int letter = typedLetter();
        if (letter == 'Z' && !keyEvent.isShiftDown())
        {
            undo();
        }
        else if (letter == 'Y' || letter == 'Z')
        {
            redo();
        }
        else if (activeTab == UIBuilder.Tab.OSCILLABSTRACT && oscillabstract != null)
        {
            handleSelectionShortcut(letter);
        }
    }

    /**
     * The (upper case) letter on the key that was pressed, following the keyboard layout. With Ctrl down, key holds a
     * control character, so this goes by the key code. But with the OpenGL renderers (NEWT) the key code is that of
     * the key at the same place on a US keyboard, e.g. 'W' for the Z key on AZERTY, so take NEWT's key symbol then.
     */
    private int typedLetter()
    {
        if (keyEvent.getNative() instanceof com.jogamp.newt.event.KeyEvent newtEvent)
        {
            return newtEvent.getKeySymbol();
        }
        return keyCode;
    }

    private void closeOscillabstractModal() {
        if (oscModal != null) {
            oscModal.close();
            oscModal = null;
        }
    }

    @Override
    public void mouseDragged()
    {
        this.mouseDragged = true;
        updateProgramState();
    }

    private void updateProgramState() {
        // While a modal is open it gets the mouse everywhere in the window, not only over the workspace
        oscState.setMousePressed(mousePressed && (mouseInOscWorkspace() || oscModal != null));
        oscState.setMouseButton(mouseButton);
        oscState.setMouseX(mouseX);
        oscState.setMouseY(mouseY);
        oscState.setFrameCount(frameCount);
        oscState.setWidth(oscWidth);
        oscState.setHeight(oscHeight);
        oscState.setKeyPressed(keyPressed);
        oscState.setPressedKey(key);
        oscState.setPressedKeyCode(keyCode);
        oscState.setpMouseX(pmouseX);
        oscState.setpMouseY(pmouseY);
        oscState.setFrameRate(frameRate);
    }

    private void handleSelectionShortcut(int letter)
    {
        switch (letter)
        {
            case 'A' -> oscillabstract.selectAll();
            case 'C' -> oscillabstract.copySelection();
            case 'X' -> oscillabstract.cutSelection();
            case 'D' -> oscillabstract.duplicateSelection();
            case 'V' ->
            {
                // Pasted at the mouse when it's over the workspace, so take where it is now
                updateProgramState();
                oscillabstract.paste(oscState);
            }
            default -> {}
        }
    }

    private void closeSelectionDialogs()
    {
        if (sourceSelectionDialog != null)
        {
            sourceSelectionDialog.close();
        }
        if (effectSelectionDialog != null)
        {
            effectSelectionDialog.close();
        }
    }

    /**
     * Runs the Oscillabstract workspaces without drawing them, for when their tab isn't shown. The workspace isn't
     * on screen, so it gets no mouse input (it could otherwise react to clicks in the same area on another tab).
     */
    private void processOscillabstract()
    {
        boolean pressed = oscState.isMousePressed();
        oscState.setMousePressed(false);
        oscillabstract.process(oscState);
        oscState.setMousePressed(pressed);
    }

    @Override
    public void exit()
    {
        outputManager.haltAll();
        saveSettings();
        midiContainer.close();
        oscReceiver.close();
        artNetReceiver.close();
        blenderReceiver.close();
        super.exit();
    }

    /**
     * Title and status next to the "Port..." button built in UIBuilder.configureSettingsTab().
     */
    private void drawOscSettings()
    {
        fill(uiConfig.getFontColor());
        textFont(getFont(32));
        textAlign(LEFT, CENTER);
        text("OSC input", UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_OSC_TOP);
        textFont(getFont(22));
        if (!oscReceiver.isListening() && oscReceiver.getPort() > 0)
        {
            fill(220, 120, 80);
        }
        text(oscReceiver.getStatus(), UIBuilder.SETTINGS_LABEL_X + UIBuilder.SETTINGS_AUDIO_BUTTON_WIDTH + 24,
            UIBuilder.SETTINGS_OSC_BUTTON_Y + UIBuilder.SETTINGS_BUTTON_SIZE / 2f);
        fill(uiConfig.getFontColor(), 150);
        textFont(getFont(18));
        text("For External signal elements and scripts in Oscillabstract",
            UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_OSC_BUTTON_Y + UIBuilder.SETTINGS_BUTTON_SIZE + 16);
    }

    private void drawSettings()
    {
        // Labels and values next to the -/+ buttons built in UIBuilder.configureSettingsTab()
        fill(uiConfig.getFontColor());
        textFont(getFont(32));
        textAlign(LEFT, CENTER);
        text("Matrix size", UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_TOP - 70);
        textFont(getFont(28));
        int[] values = {matrix.getRows(), matrix.getEffects(), matrix.getOutputs()};
        for (int i = 0; i < values.length; i++)
        {
            float y = UIBuilder.settingsRowY(i) + UIBuilder.SETTINGS_BUTTON_SIZE / 2f;
            text(UIBuilder.MATRIX_SIZE_LABELS[i], UIBuilder.SETTINGS_LABEL_X, y);
            textAlign(CENTER, CENTER);
            text(values[i], UIBuilder.SETTINGS_VALUE_X, y);
            textAlign(LEFT, CENTER);
        }
        fill(uiConfig.getFontColor(), 150);
        textFont(getFont(18));
        text("Changes apply immediately. The Launchpad controls the top left 8x8 cells.",
            UIBuilder.SETTINGS_LABEL_X, UIBuilder.settingsRowY(values.length) + 20);
        midiDevicesPanel.draw();

        // Title and current device next to the "Choose..." button built in UIBuilder.configureSettingsTab()
        fill(uiConfig.getFontColor());
        textFont(getFont(32));
        textAlign(LEFT, CENTER);
        text("Audio input", UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_AUDIO_TOP);
        textFont(getFont(22));
        String audioInput = settings.getAudioInputDevice();
        text(audioInput == null ? "System default" : audioInput,
            UIBuilder.SETTINGS_LABEL_X + UIBuilder.SETTINGS_AUDIO_BUTTON_WIDTH + 24,
            UIBuilder.SETTINGS_AUDIO_BUTTON_Y + UIBuilder.SETTINGS_BUTTON_SIZE / 2f);
        drawOscSettings();
        drawArtNetSettings();
        if (audioProcessor.isRestartNeeded(audioInput))
        {
            fill(220, 120, 80);
            textFont(getFont(18));
            text("Restart LiveControl to switch to this device",
                UIBuilder.SETTINGS_LABEL_X + UIBuilder.SETTINGS_AUDIO_BUTTON_WIDTH + 24,
                UIBuilder.SETTINGS_AUDIO_BUTTON_Y + UIBuilder.SETTINGS_BUTTON_SIZE + 16);
        }
    }

    /**
     * Title and status next to the "Network..." button built in UIBuilder.configureSettingsTab().
     */
    private void drawArtNetSettings()
    {
        fill(uiConfig.getFontColor());
        textFont(getFont(32));
        textAlign(LEFT, CENTER);
        text("Art-Net input", UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_ARTNET_TOP);
        textFont(getFont(20));
        if (artNetReceiver.hasProblem())
        {
            fill(220, 120, 80);
        }
        // Wrapped in a box: the universes it receives make it long, and the MIDI devices are next to it
        float left = UIBuilder.SETTINGS_LABEL_X + UIBuilder.SETTINGS_AUDIO_BUTTON_WIDTH + 24;
        text(artNetReceiver.getStatus(), left, UIBuilder.SETTINGS_ARTNET_BUTTON_Y,
            UIBuilder.SETTINGS_STATUS_RIGHT - left, UIBuilder.SETTINGS_BUTTON_SIZE);
        fill(uiConfig.getFontColor(), 150);
        textFont(getFont(18));
        text("DMX from a lighting console, for External signal elements in Oscillabstract",
            UIBuilder.SETTINGS_LABEL_X, UIBuilder.SETTINGS_ARTNET_BUTTON_Y + UIBuilder.SETTINGS_BUTTON_SIZE + 14);
    }

    /**
     * Asks whether to receive Art-Net and on which network, which is remembered in the settings and applies right
     * away.
     */
    public void chooseArtNetNetwork()
    {
        boolean enabled = settings.isArtNetEnabled();
        String  address = settings.getArtNetAddress();
        SwingUtilities.invokeLater(() ->
        {
            JCheckBox         receive = new JCheckBox("Receive Art-Net (UDP port " + ArtNetHost.PORT + ")", enabled);
            JComboBox<String> network = new JComboBox<>();
            network.addItem(ALL_NETWORKS);
            List<String> addresses = networkAddresses();
            addresses.forEach(network::addItem);
            if (address != null && addresses.stream().noneMatch(item -> item.startsWith(address + " ")))
            {
                // Not on this computer now (e.g. the cable is out): keep it
                network.addItem(address);
            }
            network.setSelectedItem(address == null ? ALL_NETWORKS : addresses.stream()
                                                                              .filter(item -> item.startsWith(
                                                                                  address + " ")).findFirst()
                                                                              .orElse(address));
            network.setEnabled(enabled);
            receive.addActionListener(e -> network.setEnabled(receive.isSelected()));
            JPanel panel = new JPanel(new GridLayout(0, 1, 0, 6));
            panel.add(receive);
            panel.add(new JLabel("Network:"));
            panel.add(network);
            panel.add(new JLabel("<html>LiveControl shows up as an Art-Net node in the console, with the universes "
                + "that External signal elements use;<br>patch them to it there. Consoles often use a 2.x.x.x or "
                + "10.x.x.x network.</html>"));
            if (JOptionPane.showConfirmDialog(null, panel, "Art-Net input", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION)
            {
                return;
            }
            boolean on       = receive.isSelected();
            Object  selected = network.getSelectedItem();
            String chosen = selected == null || ALL_NETWORKS.equals(selected) ? null
                : selected.toString().split(" ")[0];
            drawThreadTasks.add(() ->
            {
                settings.setArtNetEnabled(on);
                settings.setArtNetAddress(chosen);
                listenForArtNet();
                markSettingsChanged();
            });
        });
    }

    /**
     * This computer's IPv4 addresses on the networks that are up, e.g. "2.0.0.10 (Ethernet)".
     */
    private static List<String> networkAddresses()
    {
        List<String> addresses = new ArrayList<>();
        try
        {
            for (NetworkInterface face : Collections.list(NetworkInterface.getNetworkInterfaces()))
            {
                if (!face.isUp() || face.isLoopback())
                {
                    continue;
                }
                for (InetAddress address : Collections.list(face.getInetAddresses()))
                {
                    if (address instanceof Inet4Address)
                    {
                        addresses.add(address.getHostAddress() + " (" + face.getDisplayName() + ")");
                    }
                }
            }
        }
        catch (SocketException e)
        {
            error("Can't list the networks", e);
        }
        return addresses;
    }

    /**
     * Asks for the UDP port to listen on for OSC (0 to not listen), which is remembered in the settings and applies
     * right away.
     */
    public void chooseOscPort()
    {
        int current = settings.getOscInputPort();
        SwingUtilities.invokeLater(() ->
        {
            Object answer = JOptionPane.showInputDialog(null,
                "UDP port to listen on for OSC (1 to 65535, 0 to not listen).\n"
                    + "Send OSC to this computer's address on this port; External signal elements and scripts in "
                    + "Oscillabstract get it.", "OSC input", JOptionPane.QUESTION_MESSAGE, null, null,
                String.valueOf(current));
            if (answer == null)
            {
                return;
            }
            int port;
            try
            {
                port = Integer.parseInt(answer.toString().strip());
            }
            catch (NumberFormatException e)
            {
                port = -1;
            }
            if (port < 0 || port > 65535)
            {
                JOptionPane.showMessageDialog(null, "\"" + answer + "\" is not a port: give a number from 1 to 65535, "
                    + "or 0 to not listen.", "OSC input", JOptionPane.WARNING_MESSAGE);
                return;
            }
            int chosen = port;
            drawThreadTasks.add(() ->
            {
                settings.setOscInputPort(chosen);
                oscReceiver.listen(chosen);
                markSettingsChanged();
            });
        });
    }

    /**
     * Opens the dialog to pick the audio input device for the audio sources, which is remembered in the settings.
     * The audio processor switches to it right away when it can, see {@link AudioProcessor#setInputDevice(String)}.
     */
    public void chooseAudioInput()
    {
        showModal(new AudioInputModal(settings.getAudioInputDevice(), device ->
        {
            settings.setAudioInputDevice(device);
            audioProcessor.setInputDevice(device);
            markSettingsChanged();
        }));
    }

    /**
     * Puts the sources from the settings in the matrix. Must run in setup(), after oscillabstract and audioProcessor
     * exist: the source wrappers use them when they're created.
     */
    private void loadSourcesFromSettings()
    {
        for (int row = 0; row < matrix.getRows(); row++)
        {
            matrix.setSource(row, getSourceWrapperFromSettings(row));
        }
    }

    /**
     * Puts the effects from the settings in the matrix effect columns.
     */
    private void loadEffectsFromSettings()
    {
        List<String>    types      = settings.getMatrixEffectTypes();
        List<Workspace> workspaces = settings.getMatrixEffectWorkspaces();
        for (int column = 0; column < Math.min(types.size(), matrix.getEffects()); column++)
        {
            EffectType type = EffectType.fromName(types.get(column));
            if (type == EffectType.OSCILLABSTRACT && column < workspaces.size() && workspaces.get(column) != null)
            {
                Workspace workspace = workspaces.get(column);
                registerLoadedWorkspace(workspace);
                matrix.setEffect(column, new OscillabstractEffect(effectHost, workspace));
            }
            else
            {
                // An Oscillabstract effect without a saved workspace gets a new one
                matrix.setEffect(column, createEffect(column, type));
            }
        }
    }

    /**
     * Whether the key that was pressed is the tap key of the BPM panel. Not while typing (in Oscillabstract or a
     * dialog), with Ctrl, Alt or Cmd, or when the key repeats because it's held down.
     */
    private boolean isTapKey()
    {
        String tapKey = settings.getBeat().getTapKey();
        if (tapKey == null || tapKey.isEmpty() || key == CODED || keyEvent == null || oscModal != null
            || (oscillabstract != null && oscillabstract.isTyping()))
        {
            return false;
        }
        if (keyEvent.isControlDown() || keyEvent.isMetaDown() || keyEvent.isAltDown()
            || keyEvent.isAutoRepeat())
        {
            return false;
        }
        return Character.toUpperCase(key) == Character.toUpperCase(tapKey.charAt(0));
    }

    /**
     * Taps the tempo, see {@link BeatClock#tap(long)}.
     *
     * @param time when the tap happened, in {@link System#nanoTime()}
     */
    public void tapTempo(long time)
    {
        beatClock.tap(time);
        markSettingsChanged();
    }

    /**
     * When an input event happened, in {@link System#nanoTime()}: Processing hands events over at the start of the
     * next frame, which is too late for tapping a tempo.
     *
     * @param millis the event's time, in {@link System#currentTimeMillis()}
     */
    private static long eventTime(long millis)
    {
        long now   = System.nanoTime();
        long delay = System.currentTimeMillis() - millis;
        // An event time that's off (another clock, or none) counts as now
        return delay > 0 && delay < 200 ? now - delay * 1_000_000L : now;
    }

    private void drawDefault()
    {
        matrix.display(this);
        beatPanel.draw();
        recordingsPanel.draw();
    }

    /**
     * The tempo clock, which Oscillabstract and the BPM panel follow.
     */
    public BeatClock getBeatClock()
    {
        return beatClock;
    }

    public BeatSettings getBeatSettings()
    {
        return settings.getBeat();
    }

    public void halveTempo()
    {
        beatClock.halve();
        markSettingsChanged();
    }

    public void doubleTempo()
    {
        beatClock.doubleTempo();
        markSettingsChanged();
    }

    public void setTempo(double bpm)
    {
        beatClock.setBpm(bpm);
        markSettingsChanged();
    }

    /**
     * Switches between following the tapped tempo (manual) and the beat of the audio input (auto).
     */
    public void toggleBeatMode()
    {
        beatClock.setAuto(!beatClock.isAuto());
        log("Tempo: " + (beatClock.isAuto() ? "auto, following the audio input" : "manual"));
        markSettingsChanged();
    }

    public void chooseTimeSignature()
    {
        showModal(new TimeSignatureModal(beatClock.getBeatsPerBar(), beatClock.getBeatUnit(), (beats, unit) ->
        {
            beatClock.setTimeSignature(beats, unit);
            markSettingsChanged();
        }));
    }

    public void configureBeatDetection()
    {
        showModal(new BeatDetectionModal(beatClock, settings.getBeat(), this::markSettingsChanged));
    }

    private @NotNull Optional<PShape> loadIconShape(String key)
    {
        String fileName = "data/icons/" + key + ".svg";
        File   file     = sketchFile(fileName);
        if (file.exists())
        {
            return Optional.of(new PShapeSVG(loadXML(fileName)));
        }
        else
        {
            log("Could not find icon file " + fileName);
            return Optional.empty();
        }
    }

    private boolean workspaceNameTaken(String name)
    {
        return oscillabstract.getWorkspaces().stream().anyMatch(workspace -> name.equals(workspace.getName()));
    }

    private @NotNull PGraphics shapeToPGraphic(int width, int height, int backgroundColor, int foregroundColor,
        PShape shape)
    {
        PGraphics def = createGraphics(width, height);
        def.beginDraw();
        def.background(backgroundColor);
        def.fill(foregroundColor);
        def.stroke(foregroundColor);
        // Draw with the fill and stroke set above. (setFill() on a PShapeSVG doesn't reach its child paths.)
        shape.disableStyle();
        def.shape(shape, 0, 0, width, height);
        def.endDraw();
        return def;
    }

    /**
     * Makes sure every matrix row has its "modify source" button. Buttons are only ever added: when the matrix
     * shrinks, the extra ones hide themselves, and they're reused when it grows again.
     */
    private void ensureModifySourceButtons()
    {
        while (modifySourceButtons < matrix.getRows())
        {
            UIBuilder.modifySourceButton(gui, this, modifySourceButtons)
                     .setVisible(activeTab == UIBuilder.Tab.DEFAULT);
            modifySourceButtons++;
        }
    }

    /**
     * Changes the size of the matrix right away and remembers it in the settings. See {@link Matrix#resize}.
     */
    public void resizeMatrix(int rows, int effects, int outputs)
    {
        matrix.resize(rows, effects, outputs);
        // Outputs in slots that are no longer in the matrix get no new frames; don't let them keep the last one
        outputManager.blankSlotsFrom(matrix.getOutputs());
        storeMatrixSize();
        ensureModifySourceButtons();
    }

    /**
     * Makes a new, empty workspace (just an output) with a name that isn't taken yet, and registers it so it runs and
     * shows up in the Oscillabstract tab.
     *
     * @param select also make it the workspace shown in the Oscillabstract tab
     */
    public Workspace createWorkspace(boolean select)
    {
        Workspace workspace = Oscillabstract.createEmptyWorkspace(oscState, freeWorkspaceName("Workspace "));
        oscillabstract.registerWorkspace(workspace);
        if (select)
        {
            oscillabstract.activateWorkspace(workspace);
        }
        refreshWorkspaceButtons();
        return workspace;
    }

    /**
     * Says the settings changed, so they're saved soon (see {@link #autosaveSettings()}). Call it after every change
     * that ends up in the settings file. Safe to call from any thread.
     */
    public void markSettingsChanged()
    {
        settingsChangedAt = millis();
        settingsChanged = true;
    }

    private boolean loadOscillabstractFile(File file)
    {
        try
        {
            List<IldaFrameWrapper> frames = new FileWrapper(file.getAbsolutePath()).getFramesFromBytes();
            oscState.addFrames(frames);
            log("Loaded " + frames.size() + " frames from " + file.getName());
            return true;
        }
        catch (Exception e)
        {
            log("Could not read ILDA file " + file + ": " + e.getMessage());
            return false;
        }
    }

    private void sizeOscillabstractPanel()
    {
        oscWidth = width - oscX - oscPadding;
        oscHeight = height - oscY - oscPadding;

        oscillabstractViewport = createGraphics(width, height);
        oscillabstractViewport.beginDraw();
        oscillabstractViewport.fill(uiConfig.getBackgroundColor(), 255);
        oscillabstractViewport.noStroke();
        oscillabstractViewport.rect(0, 0, width, oscY);
        oscillabstractViewport.rect(0, oscY + oscHeight, width, height - oscY - oscHeight);
        oscillabstractViewport.rect(0, oscY, oscX, oscHeight);
        oscillabstractViewport.rect(oscX + oscWidth, oscY, width - oscX - oscWidth, oscHeight);
        oscillabstractViewport.endDraw();

        oscState.setX(oscX);
        oscState.setY(oscY);
        oscState.setWidth(oscWidth);
        oscState.setHeight(oscHeight);
    }

    /**
     * Brings the workspace list in the Oscillabstract tab up to date: a button for every workspace, then the "New
     * workspace" button. Buttons are made once per workspace and reused.
     */
    private void refreshWorkspaceButtons()
    {
        if (workspaceButtons == null || gui == null)
        {
            return; // Before the UI is built; setup() calls this again once it is
        }
        for (Workspace workspace : oscillabstract.getWorkspaces())
        {
            workspaceButtonMap.computeIfAbsent(workspace, w -> gui.addButton("Workspace button " + w.getName())
                                                                  .setTitle(w.getName())
                                                                  .setPressAction(
                                                                      () -> oscillabstract.activateWorkspace(w))
                                                                  .setSize(200, 50)
                                                                  .setGroupIndex(
                                                                      UIBuilder.Tab.OSCILLABSTRACT.ordinal()));
        }
        workspaceButtons.clear();
        workspaceButtonMap.values().forEach(workspaceButtons::addElement);
    }

    /**
     * A fresh effect for an effect column. An Oscillabstract effect gets a new workspace of its own, with an external
     * input and output.
     */
    private Effect createEffect(int column, EffectType type)
    {
        if (type == EffectType.OSCILLABSTRACT)
        {
            Workspace workspace = Oscillabstract.createExternalWorkspace(oscState, freeWorkspaceName("Effect "));
            oscillabstract.registerWorkspace(workspace);
            oscillabstract.activateWorkspace(workspace);
            refreshWorkspaceButtons();
            return new OscillabstractEffect(effectHost, workspace);
        }
        return type.create(new EffectConfigurator(this, "Effect " + (column + 1) + " "));
    }

    /**
     * Shows a modal on top of everything, replacing one that's already open.
     */
    public void showModal(Modal modal)
    {
        closeOscillabstractModal();
        oscModal = modal;
    }

    public void activateTab(UIBuilder.Tab tab)
    {
        closeSelectionDialogs();
        closeOscillabstractModal();
        this.activeTab = tab;
        if (tab == UIBuilder.Tab.OSCILLABSTRACT)
        {
            initOscillabstract();
        }
        if (tab == UIBuilder.Tab.MIDI)
        {
            // Presets saved or copied into the presets folder since show up
            midiMapper.reloadPresets();
        }
    }

    private void drawOscillabstract()
    {
        hint(DISABLE_DEPTH_MASK);
        fill(0);
        noStroke();
        rect(oscX, oscY, oscWidth, oscHeight);
        // Keep the mouse away from the workspace while a modal is open on top of it
        boolean pressed = oscState.isMousePressed();
        if (oscModal != null) {
            oscState.setMousePressed(false);
        }
        oscillabstract.update(oscState, this.g);
        oscState.setMousePressed(pressed);
        image(oscillabstractViewport, 0, 0);

        // Mark the selected workspace in the list, and say what to do when none is
        Workspace active = oscillabstract.getActiveWorkspace();
        workspaceButtonMap.forEach((workspace, button) ->
            button.setTitle(workspace == active ? "> " + workspace.getName() : workspace.getName()));
        if (active == null)
        {
            fill(uiConfig.getFontColor(), 150);
            textFont(getFont(24));
            textAlign(CENTER, CENTER);
            text(oscillabstract.getWorkspaces().isEmpty()
                    ? "No workspaces yet. Create one with the + button on the left."
                    : "Select a workspace on the left.",
                oscX + oscWidth / 2f, oscY + oscHeight / 2f);
        }
    }

    /**
     * Goes to the Oscillabstract tab, with the given workspace selected.
     */
    public void showWorkspace(Workspace workspace)
    {
        oscillabstract.activateWorkspace(workspace);
        activateUITab(UIBuilder.Tab.OSCILLABSTRACT);
    }

    /**
     * Asks for confirmation, then deletes the workspace selected in the Oscillabstract tab. The question says which
     * matrix rows are affected.
     */
    public void confirmDeleteActiveWorkspace()
    {
        Workspace workspace = oscillabstract.getActiveWorkspace();
        if (workspace == null)
        {
            return;
        }
        StringBuilder message = new StringBuilder("Delete \"" + workspace.getName()
            + "\"? Everything in it is lost; this can't be undone.");
        for (int row = 0; row < matrix.getRows(); row++)
        {
            if (matrix.getSource(row) instanceof OscillabstractSourceWrapper wrapper && wrapper.usesWorkspace(
                workspace))
            {
                message.append("\n\nRow ").append(row + 1).append(" plays this workspace. ")
                       .append(wrapper.getWorkspaceCount() > 1
                           ? "It will switch to another of its workspaces."
                           : "It will become empty.");
            }
        }
        for (int column = 0; column < matrix.getEffects(); column++)
        {
            if (matrix.getEffect(column) instanceof OscillabstractEffect effect && effect.getWorkspace() == workspace)
            {
                message.append("\n\nEffect ").append(column + 1).append(" uses this workspace. It will become None.");
            }
        }
        showModal(new ConfirmationModal("Delete workspace", message.toString(), "Delete",
            () -> deleteWorkspace(workspace)));
    }

    /**
     * Deletes a workspace: matrix rows that play it switch to another of their workspaces, or become empty when it
     * was their only one; then it's removed from Oscillabstract and from the list.
     */
    public void deleteWorkspace(Workspace workspace)
    {
        for (int row = 0; row < matrix.getRows(); row++)
        {
            if (matrix.getSource(row) instanceof OscillabstractSourceWrapper wrapper
                && !wrapper.removeWorkspace(workspace))
            {
                matrix.setSource(row, new EmptySourceWrapper());
            }
        }
        for (int column = 0; column < matrix.getEffects(); column++)
        {
            if (matrix.getEffect(column) instanceof OscillabstractEffect effect && effect.getWorkspace() == workspace)
            {
                matrix.setEffect(column, new TrivialEffect());
            }
        }
        oscillabstract.removeWorkspace(workspace);
        GuiButton button = workspaceButtonMap.remove(workspace);
        if (button != null)
        {
            gui.elements.remove(button);
        }
        refreshWorkspaceButtons();
        markSettingsChanged();
        log("Deleted workspace " + workspace.getName());
    }

    public void saveActiveWorkspace()
    {
        Workspace workspace = oscillabstract.getActiveWorkspace();
        if (workspace == null)
        {
            return;
        }
        String fileName = workspace.getName().replaceAll("[\\\\/:*?\"<>|]", "_") + "." + WORKSPACE_EXTENSION;
        // The chooser calls back on the Swing thread, so hand the work to the draw thread
        FileChooser.save("Save workspace", WORKSPACE_FILE_DESCRIPTION, WORKSPACE_EXTENSION,
            new File(sketchPath(), fileName), target -> drawThreadTasks.add(() ->
            {
                try
                {
                    Oscillabstract.writeWorkspace(workspace, target);
                    log("Saved workspace " + workspace.getName() + " to " + target);
                }
                catch (Exception e)
                {
                    error("Could not save workspace " + workspace.getName() + " to " + target, e);
                }
            }));
    }

    public void loadIntoActiveWorkspace()
    {
        Workspace workspace = oscillabstract.getActiveWorkspace();
        if (workspace == null)
        {
            return;
        }
        // The chooser calls back on the Swing thread, so hand the work to the draw thread
        FileChooser.open("Load workspace", WORKSPACE_FILE_DESCRIPTION, WORKSPACE_EXTENSION, new File(sketchPath()),
            file -> drawThreadTasks.add(() ->
            {
                if (!oscillabstract.getWorkspaces().contains(workspace))
                {
                    log("Workspace " + workspace.getName() + " was deleted, not loading " + file);
                    return;
                }
                try
                {
                    Workspace loaded = Oscillabstract.readWorkspace(file);
                    // Undoable, which also gets the settings saved
                    oscillabstract.recordEdit(workspace, () -> workspace.copyFrom(loaded));
                    log("Loaded " + file + " into workspace " + workspace.getName());
                }
                catch (Exception e)
                {
                    error("Could not load workspace from " + file, e);
                }
            }));
    }

    public void undo()
    {
        // While recording, undo throws the recording away instead. That isn't on the stack, so there's no redo.
        if (matrixRecorder.isRecording())
        {
            matrixRecorder.cancelRecording();
            log("Recording cancelled");
            return;
        }
        if (actions.isEmpty())
        {
            log("Nothing to undo");
        }
        else
        {
            Optional.ofNullable(actions.get(actions.size() - 1)).ifPresent(action ->
            {
                log("Undo");
                action.undo();
                actions.remove(action);
                redoList.add(action);
                markSettingsChanged();
            });
        }
    }

    private void initOscillabstract()
    {
        refreshWorkspaceButtons();
    }

    public void activateUITab(UIBuilder.Tab tab)
    {
        tabBar.setActiveTab(tab.ordinal());
        UIBuilder.activateTab(gui, tab, this);
    }

    public void addOutput(String id)
    {
        //TODO (for now, manually defined outputs only are supported which is sufficient for development)
    }

    public void removeOutput(String id)
    {
        outputManager.removeOutput(id);
    }

    @Override
    public int getMouseX()
    {
        return mouseX;
    }

    @Override
    public int getMouseY()
    {
        return mouseY;
    }

    @Override
    public int getPMouseX()
    {
        return pmouseX;
    }

    @Override
    public int getPMouseY()
    {
        return pmouseY;
    }

    @Override
    public boolean isMouseClicked()
    {
        return mouseClicked;
    }

    @Override
    public boolean isMouseReleased()
    {
        return mouseReleased;
    }

    @Override
    public boolean isMousePressed()
    {
        // A modal gets the mouse on its own: nothing underneath it (sliders, ...) may react to a press
        return mousePressed && oscModal == null && !pressBlockedByModal;
    }

    @Override
    public boolean isMouseDragged()
    {
        return mouseDragged;
    }

    @Override
    public void releaseMouse()
    {
        this.mouseReleased = true;
        this.mouseClicked = false;
        oscState.setMousePressed(false);
    }

    @Override
    public int getGuiStrokeColor()
    {
        return uiConfig.getForegroundColor();
    }

    @Override
    public int getGuiFillColor()
    {
        return uiConfig.getIdleColor();
    }

    @Override
    public int getGuiMouseOverColor()
    {
        return uiConfig.getMouseOverColor();
    }

    @Override
    public int getGuiActiveColor()
    {
        return uiConfig.getActiveColor();
    }

    @Override
    public PFont getFont(int size)
    {
        return fonts.computeIfAbsent(size, s -> createFont("Roboto", s));
    }

    public void redo()
    {
        if (redoList.isEmpty())
        {
            log("Nothing to redo");
        }
        else
        {
            log("Redo");
            UndoableAction action = redoList.removeLast();
            action.execute();
            // Back on the undo stack, so it can be undone again (and without clearing what's left to redo)
            actions.add(action);
            markSettingsChanged();
        }
    }

    public void doAction(ISimpleAction action)
    {
        action.execute();
    }

    /**
     * Whether an action is the last one on the undo stack, so a change that goes on can extend it instead of adding
     * another.
     */
    public boolean isLastAction(UndoableAction action)
    {
        return !actions.isEmpty() && actions.get(actions.size() - 1) == action;
    }

    /**
     * Puts an action that has already happened on the undo stack, without executing it.
     */
    public void recordAction(UndoableAction action)
    {
        actions.add(action);
        redoList.clear();
        markSettingsChanged();
    }

    /**
     * An undoable action for an edit the user made in an Oscillabstract workspace. Undoing or redoing it shows that
     * workspace, so the change can be seen.
     */
    private UndoableAction workspaceEditAction(WorkspaceEdit edit)
    {
        return new UndoableAction()
        {
            @Override
            public void execute()
            {
                applyWorkspaceEdit(edit, edit::redo);
            }

            @Override
            public void undo()
            {
                applyWorkspaceEdit(edit, edit::undo);
            }
        };
    }

    private void applyWorkspaceEdit(WorkspaceEdit edit, Runnable change)
    {
        // A modal can hold on to an element, which is replaced by a new one
        closeOscillabstractModal();
        Workspace workspace = edit.workspace();
        // activateWorkspace() would bring back a workspace that was deleted since
        if (oscillabstract.getWorkspaces().contains(workspace))
        {
            showWorkspace(workspace);
        }
        change.run();
    }

    public void confirmResetActiveWorkspace()
    {
        Workspace workspace = oscillabstract.getActiveWorkspace();
        if (workspace == null)
        {
            return;
        }
        showModal(new ConfirmationModal("Reset workspace", "Remove everything from \"" + workspace.getName()
            + "\"?", "Reset", () ->
        {
            if (oscillabstract.getActiveWorkspace() == workspace)
            {
                oscillabstract.resetWorkspace(oscState);
            }
        }));
    }

    @Override
    public void setMouseOverInfoText(String infoText)
    {
        //TODO
    }

    @Override
    public void addGuiElement(GuiElement<?> element)
    {
        gui.addGuiElement(element);
    }

    @Override
    public float getSliderDampFactor()
    {
        return 0.25f;
    }

    @Override
    public int getWidth()
    {
        return width;
    }

    @Override
    public int getHeight()
    {
        return height;
    }

    @Override
    public int getActiveGroupIndex()
    {
        return activeTab.ordinal();
    }

    @Override
    public void doAction(IAction action)
    {
        if (action instanceof ISimpleAction simpleAction)
        {
            doAction(simpleAction);
        }
        else if (action instanceof UndoableAction undoableAction)
        {
            doAction(undoableAction);
        }
        else
        {
            // E.g. a lambda: not undoable, but it should still run
            action.execute();
        }
    }

    public UIConfig getUiConfig()
    {
        return uiConfig;
    }

    public void doAction(UndoableAction action)
    {
        action.execute();
        recordAction(action);
    }

    public AudioProcessor getAudioProcessor()
    {
        return audioProcessor;
    }

    public void setFlash(boolean b)
    {
        matrix.setFlashMode(b);
    }

    public void setFlashToggle(GuiToggle flashToggle)
    {
        this.flashToggle = flashToggle;
    }

    /**
     * Switches flash mode, undoably, like the toggle on the Play tab.
     */
    public void toggleFlashMode()
    {
        doAction(matrix.isFlashMode() ? new FlashDisabledAction(this) : new FlashEnabledAction(this));
    }

    /**
     * Starts recording the matrix, or stops and stores the recording, like the record button on the Play tab.
     */
    public void toggleRecording()
    {
        if (matrixRecorder.isRecording())
        {
            stopRecording();
        }
        else
        {
            matrixRecorder.startRecording();
        }
    }

    /**
     * Plays a recording, or stops it when it's playing, like clicking it on the Play tab.
     */
    public void toggleRecordingPlayback(int index)
    {
        if (matrixRecorder.isPlaying(index))
        {
            matrixRecorder.stop(index);
        }
        else
        {
            matrixRecorder.play(index, millis());
        }
    }

    /**
     * Stops all lasers, like Esc.
     */
    public void haltAll()
    {
        outputManager.haltAll();
        log("Halted all outputs");
    }

    /**
     * Sets the intensity of the output in a matrix output slot, if there's one, and remembers it.
     */
    public void setSlotIntensity(int slot, float intensity)
    {
        if (slot < 0 || slot >= outputManager.getSlots().size())
        {
            return;
        }
        String id = outputManager.getSlot(slot);
        if (id != null)
        {
            outputManager.setIntensity(id, intensity);
            markSettingsChanged();
        }
    }

    public OutputManager getOutputManager()
    {
        return outputManager;
    }

    public ProjectionMapper getProjectionMapper()
    {
        return projectionMapper;
    }

    public MidiMapper getMidiMapper()
    {
        return midiMapper;
    }

    /**
     * Maps the next MIDI control that's pressed or moved to a target, see {@link MidiMapper#startLearning(String)}.
     */
    public void learnMidi(String target)
    {
        // Asking again for the same target cancels, e.g. right-clicking the same cell twice
        if (target.equals(midiMapper.getLearningTarget()))
        {
            midiMapper.cancelLearning();
        }
        else
        {
            midiMapper.startLearning(target);
        }
    }

    /**
     * Runs work on the draw thread, at the start of the next frame. Safe to call from any thread.
     */
    public void runOnDrawThread(Runnable task)
    {
        drawThreadTasks.add(task);
    }

    public ProgramState getOscState()
    {
        return oscState;
    }

    public Oscillabstract getOscillabstract()
    {
        return oscillabstract;
    }

    public void setOscillabstractWorkspaceButtons(GuiLinearLayout guiLinearLayout)
    {
        this.workspaceButtons = guiLinearLayout;
    }

    public PImage getIcon(String name, int w, int h)
    {
        return shapeToPGraphic(w, h, color(0, 0), color(255, 255), loadIconShape(name).orElse(new PShape()));
    }

    public void modifySource(int index)
    {
        sourceSelectionDialog.open(index);
    }

    public void selectEffect(int column)
    {
        effectSelectionDialog.open(column);
    }

    /**
     * Opens the workspace of an Oscillabstract effect in the Oscillabstract tab. Other effects have nothing to edit.
     */
    public void editEffect(int column)
    {
        if (matrix.getEffect(column) instanceof OscillabstractEffect effect)
        {
            showWorkspace(effect.getWorkspace());
        }
    }

    /**
     * Replaces the effect of a matrix effect column with a fresh effect of the given type (undoable).
     */
    public void replaceEffect(int column, EffectType type)
    {
        doAction(new ReplaceEffectAction(matrix, column, createEffect(column, type)));
    }

    public Matrix getLaserMatrix() {
        return matrix;
    }

    /**
     * Replaces the source of a matrix row with a fresh source of the given type (undoable). For an
     * ILDA folder
     * player, a folder chooser is shown first and the source is only replaced once a folder was
     * picked.
     */
    public void replaceSource(int row, SourceSelectionDialog.SourceType type) {
        switch (type) {
            // The chooser calls back on the Swing thread, so hand the work to the draw thread
            case ILDA_FOLDER -> FileChooser.openFolder("Select a folder with ILDA files", lastIldaFolder(),
                folder -> drawThreadTasks.add(() ->
                {
                    settings.setLastIldaFolder(folder.getAbsolutePath());
                    markSettingsChanged();
                    applySource(row, new IldaFolderPlayerSourceWrapper(folder, this));
                }));
            case AUDIO -> applySource(row, new AudioEffectsSourceWrapper(this));
            case BEAMS -> applySource(row, new BeamSourceWrapper(this));
            // Always a new workspace of its own, which becomes the selected one in the Oscillabstract tab
            case OSCILLABSTRACT -> applySource(row,
                new OscillabstractSourceWrapper(this, List.of(createWorkspace(true))));
            case SCENE_PATHS -> applySource(row, new ScenePathsSourceWrapper(this));
            case EMPTY -> applySource(row, new EmptySourceWrapper());
        }
    }

    /**
     * The folder last picked for an ILDA folder source, or null when there is none or it's gone.
     */
    private File lastIldaFolder()
    {
        return Optional.ofNullable(settings.getLastIldaFolder())
                       .map(File::new)
                       .filter(File::isDirectory)
                       .orElse(null);
    }

    private void applySource(int row, SourceWrapper source) {
        source.next(); // Load a first frame, so the new source is visible straight away
        doAction(new ReplaceSourceAction(matrix, row, source));
    }

}
