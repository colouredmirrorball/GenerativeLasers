package be.cmbsoft.livecontrol.ui;

import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.Matrix;
import be.cmbsoft.livecontrol.actions.AddOutput;
import be.cmbsoft.livecontrol.actions.FlashDisabledAction;
import be.cmbsoft.livecontrol.actions.FlashEnabledAction;
import cmbsoft.cgui.actions.IAction;
import cmbsoft.cgui.widgets.AnchoredPositionCalculator;
import cmbsoft.cgui.widgets.GUI;
import cmbsoft.cgui.widgets.GUIContainer;
import cmbsoft.cgui.widgets.GuiElement;
import cmbsoft.cgui.widgets.GuiLinearLayout;
import cmbsoft.cgui.widgets.GuiTabBar;
import cmbsoft.cgui.widgets.GuiToggle;
import cmbsoft.cgui.widgets.PositionCalculator;
import processing.core.PVector;

import static be.cmbsoft.livecontrol.LiveControl.log;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.ABOUT;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.DEFAULT;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.MAPPING;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.MIDI;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.OSCILLABSTRACT;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.OUTPUTS;
import static be.cmbsoft.livecontrol.ui.UIBuilder.Tab.SETTINGS;
import static cmbsoft.cgui.widgets.GuiElement.GLOBAL_GROUP;
import static cmbsoft.cgui.widgets.PositionType.UPPER_LEFT_ANCHOR;
import static cmbsoft.cgui.widgets.PositionType.UPPER_RIGHT_ANCHOR;

public class UIBuilder
{

    private static final int MODIFY_SOURCE_BUTTON_SIZE = 64;
    private static final int WORKSPACE_ICON_SIZE       = 48;
    private static final int WORKSPACE_TOOLBAR_Y       = 100;
    private static final int TAB_HEIGHT     = 64;
    private static final int TAB_PADDING    = 24;
    private static final int TAB_FONT_SIZE  = 32;
    private static final int UNDO_REDO_SIZE = 64;

    private static final String REPOSITORY_URL = "https://github.com/colouredmirrorball/GenerativeLasers";
    private static final String ABOUT_TEXT     = """
        Generative Lasers - LiveControl
        
        LiveControl is an open-source tool for real-time manipulation of generative laser\s
        visuals. It lets you route sources through effects, manage outputs, and shape oscillabstract\s
        workspaces with performance-focused ergonomics.
        
        Core ideas:
         • Fast access to live parameters
         • Modular outputs for flexible routing
         • Extensible actions & workspaces
        
        Useful links (see buttons below):
         • Project Repository
         • Documentation
         • Issue Tracker
        
        Thank you for using Generative Lasers. Contributions and feedback are welcome!""";

    // Settings tab layout, shared with LiveControl.drawSettings() which draws the labels and values
    public static final int      SETTINGS_LABEL_X     = 40;
    public static final int      SETTINGS_TOP         = 200;
    public static final int      SETTINGS_ROW_SPACING = 90;
    public static final int      SETTINGS_BUTTON_SIZE = 64;
    public static final int      SETTINGS_MINUS_X     = 360;
    public static final int      SETTINGS_VALUE_X     = SETTINGS_MINUS_X + SETTINGS_BUTTON_SIZE + 50;
    public static final int      SETTINGS_PLUS_X      = SETTINGS_VALUE_X + 50;
    public static final String[] MATRIX_SIZE_LABELS   = {"Sources (rows)", "Effects", "Outputs"};
    // Audio input, below the matrix size
    public static final int SETTINGS_AUDIO_TOP          = settingsRowY(MATRIX_SIZE_LABELS.length) + 110;
    public static final int SETTINGS_AUDIO_BUTTON_Y     = SETTINGS_AUDIO_TOP + 40;
    public static final int SETTINGS_AUDIO_BUTTON_WIDTH = 200;
    // OSC input, below the audio input
    public static final int SETTINGS_OSC_TOP      = SETTINGS_AUDIO_BUTTON_Y + SETTINGS_BUTTON_SIZE + 80;
    public static final int SETTINGS_OSC_BUTTON_Y = SETTINGS_OSC_TOP + 40;
    // Art-Net input, below the OSC input (a bit tighter, to fit in 1080 pixels)
    public static final int SETTINGS_ARTNET_TOP      = SETTINGS_OSC_BUTTON_Y + SETTINGS_BUTTON_SIZE + 64;
    public static final int SETTINGS_ARTNET_BUTTON_Y = SETTINGS_ARTNET_TOP + 34;
    // Where status text next to a button stops: the MIDI devices are to the right
    public static final int SETTINGS_STATUS_RIGHT    = 740;

    /**
     * Builds the UI and returns the tab bar.
     */
    public static GuiTabBar buildUI(GUI gui, LiveControl parent)
    {
        GuiTabBar tabBar = gui.addTabBar()
                              .addTab("Play", DEFAULT.ordinal())
                              .addTab("Outputs", OUTPUTS.ordinal())
                              .addTab("Mapping", MAPPING.ordinal())
                              .addTab("Oscillabstract", OSCILLABSTRACT.ordinal())
                              .addTab("Settings", SETTINGS.ordinal())
                              .addTab("MIDI", MIDI.ordinal())
                              .addTab("About", ABOUT.ordinal())
                              .setTabHeight(TAB_HEIGHT)
                              .setPadding(TAB_PADDING)
                              .setFontSize(TAB_FONT_SIZE)
                              .setTabActivatedAction(index -> activateTab(gui, Tab.values()[index], parent));

        configurePlayTab(gui, parent);

        configureOutputsTab(gui, parent);

        configureOscillabstractTab(gui, parent);

        configureSettingsTab(gui, parent);

        configureAboutTab(gui, parent);

        gui.addMultipleImagesButton("Undo", parent.getIcon("undo", UNDO_REDO_SIZE, UNDO_REDO_SIZE))
           .setPosition(upperRight(84, 10))
           .setInfoText("Undo")
           // Directly: doAction() ignores plain lambdas, it only runs ISimpleActions and UndoableActions
           .setPressAction(parent::undo)
           .setGroupIndex(GLOBAL_GROUP);
        gui.addMultipleImagesButton("Redo", parent.getIcon("redo", UNDO_REDO_SIZE, UNDO_REDO_SIZE))
           .setPosition(upperRight(10, 10))
           .setInfoText("Redo")
           .setPressAction(parent::redo)
           .setGroupIndex(GLOBAL_GROUP);

        return tabBar;
    }

    public static void activateTab(GUI gui, Tab tab, LiveControl parent)
    {
        log("Activated tab: " + tab.name());
        gui.showGroup(tab.ordinal());
        parent.activateTab(tab);
    }

    private static void configurePlayTab(GUI gui, LiveControl parent)
    {
        // The "modify source" buttons, one per matrix row, are made by LiveControl as rows are added

        for (int index = 0; index < Matrix.MAX_EFFECTS; index++)
        {
            selectEffectButton(gui, parent, index);
        }


        // Kept by LiveControl, which keeps it in step with the matrix (MIDI and undo change flash mode too)
        GuiToggle flashToggle = gui.addToggle("Flash mode");
        parent.setFlashToggle(flashToggle);
        flashToggle.setEnabledAction(() -> parent.doAction(new FlashEnabledAction(parent)))
           .setDisabledAction(() -> parent.doAction(new FlashDisabledAction(parent))).setPosition(
               new PositionCalculator()
               {
                   @Override
                   public PVector updatePosition(GUIContainer parent, int width, int height)
                   {
                       return new PVector(parent.getWidth() - RecordingsPanel.X_FROM_RIGHT, 100);
                   }
               }).setSize(256, 64).setInfoText("Toggle flash mode").setFontSize(32).setGroupIndex(DEFAULT.ordinal());
    }

    private static void configureOutputsTab(GUI gui, LiveControl parent)
    {
        gui.addButton("Add output").setPosition(10, 100).setSize(256, 64).setInfoText("Add a new, unassigned output")
           .setFontSize(32).setGroupIndex(OUTPUTS.ordinal()).setPressAction(
               () -> parent.doAction(new AddOutput(parent)));

    }

    private static void configureOscillabstractTab(GUI gui, LiveControl parent)
    {
        // New / delete workspace, above the list. Delete acts on the selected workspace, so it's only there when one
        // is.
        gui.addMultipleImagesButton("New workspace", parent.getIcon("add", WORKSPACE_ICON_SIZE, WORKSPACE_ICON_SIZE))
           .setPosition(10, WORKSPACE_TOOLBAR_Y)
           .setInfoText("Create an empty workspace")
           .setPressAction(() -> parent.createWorkspace(true))
           .setGroupIndex(OSCILLABSTRACT.ordinal());
        gui.addMultipleImagesButton("Delete workspace",
               parent.getIcon("delete", WORKSPACE_ICON_SIZE, WORKSPACE_ICON_SIZE))
           .setPosition(10 + WORKSPACE_ICON_SIZE + 16, WORKSPACE_TOOLBAR_Y)
           .setInfoText("Delete the selected workspace")
           .setPressAction(parent::confirmDeleteActiveWorkspace)
           .addVisibility(ignored -> parent.getOscillabstract().getActiveWorkspace() != null)
           .setGroupIndex(OSCILLABSTRACT.ordinal());

        // Save / load / reset the selected workspace, on a second row. Also only there when a workspace is selected.
        int secondRowY = WORKSPACE_TOOLBAR_Y + WORKSPACE_ICON_SIZE + 16;
        workspaceToolbarButton(gui, parent, "Save workspace", "save", 0, secondRowY,
            "Save the selected workspace to a .osc file", parent::saveActiveWorkspace);
        workspaceToolbarButton(gui, parent, "Load workspace", "load", 1, secondRowY,
            "Replace the selected workspace with one from a .osc file", parent::loadIntoActiveWorkspace);
        workspaceToolbarButton(gui, parent, "Reset workspace", "reset", 2, secondRowY,
            "Clear the selected workspace", parent::confirmResetActiveWorkspace);

        // The workspace list (filled by LiveControl.refreshWorkspaceButtons()): a column down the left, below the
        // buttons, as tall as the window allows
        int listY = secondRowY + WORKSPACE_ICON_SIZE + 16;
        parent.setOscillabstractWorkspaceButtons(gui.addLinearLayout()
                                                    .setOrientation(GuiLinearLayout.Orientation.VERTICAL)
                                                    .setPosition(10, listY)
                                                    .setSize(new PositionCalculator()
                                                    {
                                                        @Override
                                                        public PVector updatePosition(GUIContainer container,
                                                            int width, int height)
                                                        {
                                                            return new PVector(230, container.getHeight() - listY - 20);
                                                        }
                                                    })
                                                    .setSpacing(10)
                                                    .setGroupIndex(OSCILLABSTRACT.ordinal()));
    }

    /**
     * An icon button in the workspace toolbar that acts on the selected workspace, so it's only shown when there is
     * one. column is the position in the row, starting at 0.
     */
    private static void workspaceToolbarButton(GUI gui, LiveControl parent, String name, String icon, int column,
        int y, String infoText, IAction action)
    {
        gui.addMultipleImagesButton(name, parent.getIcon(icon, WORKSPACE_ICON_SIZE, WORKSPACE_ICON_SIZE))
           .setPosition(10 + column * (WORKSPACE_ICON_SIZE + 16), y)
           .setInfoText(infoText)
           .setPressAction(action)
           .addVisibility(ignored -> parent.getOscillabstract().getActiveWorkspace() != null)
           .setGroupIndex(OSCILLABSTRACT.ordinal());
    }

    /**
     * A "-" and a "+" button for one of the matrix dimensions. delta is {rows, effects, outputs}, e.g. {0, -1, 0}.
     */
    private static void matrixSizeStepper(GUI gui, LiveControl parent, int index)
    {
        String label = MATRIX_SIZE_LABELS[index];
        int    y     = settingsRowY(index);
        gui.addButton(label + " -").setTitle("-")
           .setPosition(SETTINGS_MINUS_X, y)
           .setSize(SETTINGS_BUTTON_SIZE, SETTINGS_BUTTON_SIZE)
           .setFontSize(32)
           .setInfoText("Fewer " + label.toLowerCase())
           .setPressAction(() -> changeMatrixSize(parent, index, -1))
           .setGroupIndex(SETTINGS.ordinal());
        gui.addButton(label + " +").setTitle("+")
           .setPosition(SETTINGS_PLUS_X, y)
           .setSize(SETTINGS_BUTTON_SIZE, SETTINGS_BUTTON_SIZE)
           .setFontSize(32)
           .setInfoText("More " + label.toLowerCase())
           .setPressAction(() -> changeMatrixSize(parent, index, 1))
           .setGroupIndex(SETTINGS.ordinal());
    }

    private static void configureSettingsTab(GUI gui, LiveControl parent)
    {
        for (int index = 0; index < MATRIX_SIZE_LABELS.length; index++)
        {
            matrixSizeStepper(gui, parent, index);
        }
        gui.addButton("Choose audio input").setTitle("Choose...")
           .setPosition(SETTINGS_LABEL_X, SETTINGS_AUDIO_BUTTON_Y)
           .setSize(SETTINGS_AUDIO_BUTTON_WIDTH, SETTINGS_BUTTON_SIZE)
           .setFontSize(28)
           .setInfoText("Choose the audio input device")
           .setPressAction(parent::chooseAudioInput)
           .setGroupIndex(SETTINGS.ordinal());
        gui.addButton("Choose OSC port").setTitle("Port...")
           .setPosition(SETTINGS_LABEL_X, SETTINGS_OSC_BUTTON_Y)
           .setSize(SETTINGS_AUDIO_BUTTON_WIDTH, SETTINGS_BUTTON_SIZE)
           .setFontSize(28)
           .setInfoText("Choose the UDP port LiveControl listens on for OSC")
           .setPressAction(parent::chooseOscPort)
           .setGroupIndex(SETTINGS.ordinal());
        gui.addButton("Choose Art-Net network").setTitle("Network...")
           .setPosition(SETTINGS_LABEL_X, SETTINGS_ARTNET_BUTTON_Y)
           .setSize(SETTINGS_AUDIO_BUTTON_WIDTH, SETTINGS_BUTTON_SIZE)
           .setFontSize(28)
           .setInfoText("Switch Art-Net input on or off and choose the network it comes in on")
           .setPressAction(parent::chooseArtNetNetwork)
           .setGroupIndex(SETTINGS.ordinal());
    }

    private static void configureAboutTab(GUI gui, LiveControl parent)
    {
        gui.addLabel(ABOUT_TEXT)
           .setPosition(40, 100)
           .setSize(new PositionCalculator()
           {
               @Override
               public PVector updatePosition(GUIContainer container, int width, int height)
               {
                   return new PVector(container.getWidth() - 80, 420);
               }
           })
           .setFontSize(18)
           .setLineHeight(24)
           .setPadding(8)
           .setTextColour(parent.getUiConfig().getFontColor())
           .setBackgroundColour(parent.getUiConfig().getIdleColor())
           .setGroupIndex(ABOUT.ordinal());

        linkButton(gui, parent, "Project Repository", 40, REPOSITORY_URL);
        linkButton(gui, parent, "Documentation", 300, REPOSITORY_URL);
        linkButton(gui, parent, "Issue Tracker", 560, REPOSITORY_URL + "/issues");
    }

    public static int settingsRowY(int index)
    {
        return SETTINGS_TOP + index * SETTINGS_ROW_SPACING;
    }

    private static void changeMatrixSize(LiveControl parent, int index, int delta)
    {
        Matrix matrix  = parent.getLaserMatrix();
        int    rows    = matrix.getRows() + (index == 0 ? delta : 0);
        int    effects = matrix.getEffects() + (index == 1 ? delta : 0);
        int    outputs = matrix.getOutputs() + (index == 2 ? delta : 0);
        parent.resizeMatrix(rows, effects, outputs);
    }

    /**
     * The button next to a matrix row that opens the source selection dialog. Hidden while the row doesn't exist
     * (after the matrix was made smaller).
     */
    public static GuiElement<?> modifySourceButton(GUI gui, LiveControl parent, int index)
    {
        // Follows its row and shrinks along with the matrix cells (see Matrix.updateLayout())
        return gui.addMultipleImagesButton("Modify source " + index,
                      parent.getIcon("settings", Matrix.MAX_CELL_SIZE, Matrix.MAX_CELL_SIZE))
           .setPosition(
               new PositionCalculator()
               {
                   @Override
                   public PVector updatePosition(GUIContainer container, int width, int height)
                   {
                       return new PVector(25, parent.getLaserMatrix().getRowY(index));
                   }
               })
                  .setSize(new PositionCalculator()
                  {
                      @Override
                      public PVector updatePosition(GUIContainer container, int width, int height)
                      {
                          int size = Math.min(MODIFY_SOURCE_BUTTON_SIZE, parent.getLaserMatrix().getCellSize());
                          return new PVector(size, size);
                      }
                  })
                  .setInfoText("Modify source " + index)
           .setPressAction(() -> parent.modifySource(index))
                  .addVisibility(ignored -> index < parent.getLaserMatrix().getRows())
           .setGroupIndex(DEFAULT.ordinal());
    }

    /**
     * The button above an effect column that opens the effect selection dialog. One is made for every possible
     * effect column; the ones beyond the current amount of columns hide themselves.
     */
    private static void selectEffectButton(GUI gui, LiveControl parent, int index)
    {
        // Centred above its column, shrinking along with the matrix cells (see Matrix.updateLayout())
        gui.addMultipleImagesButton("Select effect " + index,
               parent.getIcon("settings", Matrix.EFFECT_BUTTON_SIZE, Matrix.EFFECT_BUTTON_SIZE))
           .setPosition(new PositionCalculator()
           {
               @Override
               public PVector updatePosition(GUIContainer container, int width, int height)
               {
                   Matrix matrix = parent.getLaserMatrix();
                   int    size   = effectButtonSize(matrix);
                   return new PVector(matrix.getColumnX(index) + (matrix.getCellSize() - size) / 2f,
                       matrix.getEffectButtonY() + Matrix.EFFECT_BUTTON_SIZE - size);
               }
           })
           .setSize(new PositionCalculator()
           {
               @Override
               public PVector updatePosition(GUIContainer container, int width, int height)
               {
                   int size = effectButtonSize(parent.getLaserMatrix());
                   return new PVector(size, size);
               }
           })
           .setInfoText("Select effect " + (index + 1))
           .setPressAction(() -> parent.selectEffect(index))
           .addVisibility(ignored -> index < parent.getLaserMatrix().getEffects())
           .setGroupIndex(DEFAULT.ordinal());
    }

    private static int effectButtonSize(Matrix matrix)
    {
        return Math.min(Matrix.EFFECT_BUTTON_SIZE, matrix.getCellSize());
    }

    private static void linkButton(GUI gui, LiveControl parent, String title, int x, String url)
    {
        gui.addButton(title)
           .setPosition(x, 540)
           .setSize(240, 40)
           .setFontSize(18)
           .setInfoText(url)
           .setPressAction(() -> parent.link(url))
           .setGroupIndex(ABOUT.ordinal());
    }

    public enum Tab
    {
        DEFAULT, OUTPUTS, MAPPING, OSCILLABSTRACT, SETTINGS, MIDI, ABOUT
    }

    private UIBuilder()
    {

    }

    private static AnchoredPositionCalculator upperRight(int x, int y)
    {
        AnchoredPositionCalculator calculator = new AnchoredPositionCalculator();
        calculator.setOffsetX(x);
        calculator.setOffsetY(y);
        calculator.setType(UPPER_RIGHT_ANCHOR);
        return calculator;
    }

    private static AnchoredPositionCalculator upperLeft(int x, int y)
    {
        AnchoredPositionCalculator calculator = new AnchoredPositionCalculator();
        calculator.setOffsetX(x);
        calculator.setOffsetY(y);
        calculator.setType(UPPER_LEFT_ANCHOR);
        return calculator;
    }


}

