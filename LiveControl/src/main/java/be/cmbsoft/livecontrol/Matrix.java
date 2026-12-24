package be.cmbsoft.livecontrol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.fx.Effect;
import be.cmbsoft.livecontrol.fx.EffectType;
import be.cmbsoft.livecontrol.fx.ProgramState;
import be.cmbsoft.livecontrol.fx.TrivialEffect;
import be.cmbsoft.livecontrol.midi.MidiTarget;
import be.cmbsoft.livecontrol.settings.SourceSettings;
import be.cmbsoft.livecontrol.sources.EmptySourceWrapper;
import be.cmbsoft.livecontrol.sources.Source;
import processing.core.PConstants;
import processing.core.PGraphics;

import static be.cmbsoft.livecontrol.LiveControl.log;
import static processing.core.PConstants.P3D;

/**
 * The patch matrix: one row per source, then a set of effect columns, then a set of output columns. A source is
 * sent through every effect that's enabled on its row, and then to every output that's enabled on its row.
 * <p>
 * The amount of rows, effect columns and output columns can be changed while running, see
 * {@link #resize(int, int, int)}.
 */
public class Matrix
{
    public static final int DEFAULT_ROWS    = 8;
    public static final int DEFAULT_EFFECTS = 4;
    public static final int DEFAULT_OUTPUTS = 4;
    public static final int MIN_ROWS        = 1;
    public static final int MIN_EFFECTS     = 0;
    public static final int MAX_EFFECTS     = 8;
    public static final int MIN_OUTPUTS     = 1;
    public static final int MAX_OUTPUTS     = 8;

    // Layout. Cells are square and scale with the window (see updateLayout()), between these sizes. At the maximum
    // the layout is the original one: 80 px cells, 15 px apart.
    public static final  int   MAX_CELL_SIZE  = 80;
    public static final  int   MIN_CELL_SIZE  = 12;
    private static final float PADDING_RATIO  = 15f / 80f;
    private static final int   SOURCE_X       = 250; // left edge of the source previews
    private static final int   GRID_GAP_X     = 70;  // source preview to first column, room for the next arrow
    public static final  int EFFECT_BUTTON_SIZE = 40; // the "select effect" button above every effect column
    private static final int TOP                = 80;  // top of the effect buttons, below the tabs
    private static final int EFFECT_BUTTON_GAP  = 8;
    private static final int HEADER_Y           = TOP + EFFECT_BUTTON_SIZE + EFFECT_BUTTON_GAP; // effect/output headers
    private static final int   HEADER_GAP     = 40;  // header row to first matrix row, room for the point count
    private static final int   BOTTOM_MARGIN  = 20;
    private static final int RIGHT_RESERVED = 320; // the flash toggle and the recordings panel on the right
    private static final int   ARROW_SIZE     = 20;

    public interface MatrixListener
    {
        void onUpdate(int i, int j, boolean matrix);

    }

    // Null: every output column goes straight to the output in its slot
    private FrameRouter frameRouter;

    private final Function<Integer, LaserOutputWrapper> outputProvider;
    private final List<MatrixListener>                  listeners     = new ArrayList<>();

    public void update()
    {
        // Local copies: a consistent view, even if resize() is called halfway
        SourceWrapper[]       theSources         = sources;
        boolean[][]           theMatrix          = matrix;
        List<List<IldaPoint>> theProcessedFrames = processedFrames;
        int                   theEffects         = effects;
        int                   theOutputs         = outputs;
        Effect[] theEffectSlots = effectSlots;

        for (SourceWrapper source : theSources)
        {
            Optional.ofNullable(source).map(s -> s.source).ifPresent(Source::update);
        }
        ProgramState state = System::currentTimeMillis;
        for (Effect effect : theEffectSlots)
        {
            effect.update(state);
        }
        // Go over every source
        for (int sourceIndex = 0; sourceIndex < theSources.length; sourceIndex++)
        {

            List<IldaPoint> points = Optional.ofNullable(theSources[sourceIndex])
                                             .map(SourceWrapper::getFrame)
                                             .map(IldaFrame::getCopyOnWritePoints)
                                             .orElse(new ArrayList<>());
            for (int effectIndex = 0; effectIndex < Math.min(theEffects, theEffectSlots.length); effectIndex++)
            {
                if (theMatrix[sourceIndex][effectIndex])
                {
                    points = theEffectSlots[effectIndex].apply(sourceIndex, points);
                }
            }
            theProcessedFrames.set(sourceIndex, points);
        }
        // For all outputs
        List<List<IldaPoint>> outputFrames = new ArrayList<>(theOutputs);
        for (int outputIndex = theEffects; outputIndex < theEffects + theOutputs; outputIndex++)
        {
            List<IldaPoint> frame = new ArrayList<>();
            for (int sourceIndex = 0; sourceIndex < theSources.length; sourceIndex++)
            {
                List<IldaPoint> processedPoints = theProcessedFrames.get(sourceIndex);
                if (theMatrix[sourceIndex][outputIndex] && !processedPoints.isEmpty())
                {
                    // A blanked point where the source starts, so the jump there from the previous source (or the
                    // end of the previous frame) is blanked
                    IldaPoint duplicateFirst = new IldaPoint(processedPoints.getFirst());
                    duplicateFirst.setBlanked(true);
                    frame.add(duplicateFirst);
                    frame.addAll(processedPoints);
                }
            }
            outputFrames.add(frame);
        }
        FrameRouter router = frameRouter;
        if (router != null)
        {
            router.route(outputFrames);
            return;
        }
        for (int slot = 0; slot < outputFrames.size(); slot++)
        {
            List<IldaPoint>    frame  = outputFrames.get(slot);
            LaserOutputWrapper output = outputProvider.apply(slot);
            if (frame.isEmpty())
            {
                // Nothing to show: keep the output going with a single blanked point, there's nothing to optimise
                output.project(idleFrame.getCopyOnWritePoints());
            }
            else
            {
                // Every output optimises for its own laser. The output reads the frame on its own thread.
                output.project(new CopyOnWriteArrayList<>(output.optimise(frame)));
            }
        }
    }
    private       boolean                               flashMode     = true;
    // Current layout, see updateLayout()
    private int cellSize = MAX_CELL_SIZE;
    private int padding  = Math.round(MAX_CELL_SIZE * PADDING_RATIO);

    // What outputs get when nothing is patched to them: one blanked point in the centre
    private final IldaFrame idleFrame;
    // Everything below depends on the size and is replaced as a whole by resize(). MIDI input arrives on another
    // thread, so methods that index into these take a local copy of the reference first.
    private volatile int                   effects;
    private volatile int                   outputs;
    private volatile Effect[] effectSlots;
    private volatile SourceWrapper[]       sources;
    private volatile boolean[][]           matrix;
    private volatile PGraphics[]           sourceVisualisation;
    private volatile List<List<IldaPoint>> processedFrames;

    /**
     * Creates a matrix with only empty sources; put the real ones in with {@link #setSource(int, SourceWrapper)}.
     */
    public Matrix(int rows, int effects, int outputs, Function<Integer, LaserOutputWrapper> outputProvider)
    {
        this.outputProvider = outputProvider;
        IldaPoint ildaPoint = new IldaPoint(0, 0, 0, 1, 1, 1, true);
        idleFrame = new IldaFrame();
        idleFrame.getPoints().add(ildaPoint);

        rows = clampRows(rows);
        this.effects = clampEffects(effects);
        this.outputs = clampOutputs(outputs);
        sources = new SourceWrapper[rows];
        for (int i = 0; i < rows; i++)
        {
            sources[i] = new EmptySourceWrapper();
        }
        matrix = new boolean[rows][this.effects + this.outputs];
        effectSlots = new Effect[this.effects];
        Arrays.fill(effectSlots, new TrivialEffect());
        sourceVisualisation = new PGraphics[rows];
        processedFrames = emptyFrames(rows);
    }

    public static int clampRows(int rows)
    {
        // No maximum: the UI grows along (see LiveControl.ensureModifySourceButtons())
        return Math.max(MIN_ROWS, rows);
    }

    public static int clampEffects(int effects)
    {
        return Math.max(MIN_EFFECTS, Math.min(MAX_EFFECTS, effects));
    }

    public static int clampOutputs(int outputs)
    {
        return Math.max(MIN_OUTPUTS, Math.min(MAX_OUTPUTS, outputs));
    }

    private static List<List<IldaPoint>> emptyFrames(int rows)
    {
        List<List<IldaPoint>> frames = new ArrayList<>(rows);
        for (int i = 0; i < rows; i++)
        {
            frames.add(List.of());
        }
        return frames;
    }

    public int getRows()
    {
        return sources.length;
    }

    public int getEffects()
    {
        return effects;
    }

    public int getOutputs()
    {
        return outputs;
    }

    /**
     * Changes the size of the matrix. Values are clamped to the MIN_ and MAX_ constants (rows have no maximum). Rows
     * that remain keep their
     * source; new rows start empty. Enabled cells keep their place: effect columns by their index, output columns by
     * their index among the outputs (so output 1 stays output 1, even when effect columns are added or removed).
     * Cells that fall off are dropped. Listeners are told about every cell that switched off or on, so e.g. the
     * Launchpad lights follow.
     * <p>
     * Must be called on the draw thread, like {@link #update()} and {@link #display(LiveControl)}.
     */
    public void resize(int newRows, int newEffects, int newOutputs)
    {
        newRows = clampRows(newRows);
        newEffects = clampEffects(newEffects);
        newOutputs = clampOutputs(newOutputs);
        SourceWrapper[] oldSources = sources;
        boolean[][]     oldMatrix  = matrix;
        int             oldEffects = effects;
        int             oldOutputs = outputs;
        if (newRows == oldSources.length && newEffects == oldEffects && newOutputs == oldOutputs)
        {
            return;
        }

        SourceWrapper[] newSources       = new SourceWrapper[newRows];
        PGraphics[]     newVisualisation = new PGraphics[newRows];
        Effect[] newEffectSlots = Arrays.copyOf(effectSlots, newEffects);
        for (int column = oldEffects; column < newEffects; column++)
        {
            newEffectSlots[column] = new TrivialEffect();
        }
        boolean[][]     newMatrix        = new boolean[newRows][newEffects + newOutputs];
        for (int row = 0; row < newRows; row++)
        {
            if (row < oldSources.length)
            {
                newSources[row] = oldSources[row];
                newVisualisation[row] = sourceVisualisation[row];
                if (Math.min(oldEffects, newEffects) >= 0) System.arraycopy(oldMatrix[row], 0, newMatrix[row], 0,
                    Math.min(oldEffects, newEffects));
                if (Math.min(oldOutputs, newOutputs) >= 0) System.arraycopy(oldMatrix[row], oldEffects,
                    newMatrix[row], newEffects, Math.min(oldOutputs, newOutputs));
            }
            else
            {
                newSources[row] = new EmptySourceWrapper();
            }
        }

        // Switch everything off at the old positions, then on at the new ones: output cells move when the amount
        // of effect columns changes
        forEachEnabled(oldMatrix, (row, column) -> publish(row, column, false));
        effects = newEffects;
        outputs = newOutputs;
        effectSlots = newEffectSlots;
        sources = newSources;
        sourceVisualisation = newVisualisation;
        processedFrames = emptyFrames(newRows);
        matrix = newMatrix;
        forEachEnabled(newMatrix, (row, column) -> publish(row, column, true));
        log("Matrix resized to " + newRows + " rows, " + newEffects + " effects and " + newOutputs + " outputs");
    }

    private static void forEachEnabled(boolean[][] theMatrix, CellConsumer consumer)
    {
        for (int row = 0; row < theMatrix.length; row++)
        {
            for (int column = 0; column < theMatrix[row].length; column++)
            {
                if (theMatrix[row][column])
                {
                    consumer.accept(row, column);
                }
            }
        }
    }

    public void nextSource(int row)
    {
        sources[row].next();
    }

    public void previousSource(int row)
    {
        sources[row].previous();
    }

    /**
     * Hands the frames of the output columns to a router from now on, instead of sending them to the outputs in their
     * slots directly.
     */
    public void setFrameRouter(FrameRouter frameRouter)
    {
        this.frameRouter = frameRouter;
    }

    /**
     * Gets the frame of every output column, every frame, and sends them on: see
     * {@link be.cmbsoft.livecontrol.mapping.ProjectionMapper#route(List)}.
     */
    @FunctionalInterface
    public interface FrameRouter
    {
        /**
         * @param outputFrames one frame per output column, empty when nothing is patched to it. They're new lists,
         *                     the router may change them.
         */
        void route(List<List<IldaPoint>> outputFrames);

    }

    /**
     * Left edge of a matrix column (effect columns first, then outputs) in the current layout.
     */
    public int getColumnX(int column)
    {
        return getGridX() + column * (cellSize + padding);
    }

    public int getCellSize()
    {
        return cellSize;
    }

    /**
     * Top of a matrix row (and of its source preview) in the current layout.
     */
    public int getRowY(int row)
    {
        return getGridY() + row * (cellSize + padding);
    }

    private int getGridX()
    {
        return SOURCE_X + cellSize + GRID_GAP_X;
    }

    /**
     * Top of the "select effect" buttons above the effect columns.
     */
    public int getEffectButtonY()
    {
        return TOP;
    }

    private int getGridY()
    {
        return HEADER_Y + cellSize + HEADER_GAP;
    }

    public void display(LiveControl parent)
    {
        updateLayout(parent.width, parent.height);
        int size = cellSize;
        drawSources(parent);
        int x = getGridX();
        int      y              = HEADER_Y;
        Effect[] theEffectSlots = effectSlots;
        for (int i = 0; i < effects; i++)
        {
            if (i < theEffectSlots.length)
            {
                drawEffect(parent, theEffectSlots[i], x, y, size, size);
            }
            x += size + padding;
        }
        for (int i = 0; i < outputs; i++)
        {
            LaserOutputWrapper output = outputProvider.apply(i);
            output.display(parent, x, y, size, size);
            x += size + padding;
        }
        boolean[][] theMatrix = matrix;
        // The cell whose MIDI control is being learned is outlined
        String learning = parent.getMidiMapper().getLearningTarget();
        for (int i = 0; i < theMatrix.length; i++)
        {
            x = getGridX();
            y = getRowY(i);
            for (int j = 0; j < theMatrix[i].length; j++)
            {
                String target = MidiTarget.cell(i, j);
                if (parent.isMouseClicked() && parent.isMouseOver(x, y, x + size, y + size))
                {
                    // Right-click: learn the MIDI control for this cell
                    if (parent.mouseButton == PConstants.RIGHT)
                    {
                        parent.learnMidi(target);
                    }
                    else
                    {
                        toggleAndPublish(i, j);
                    }
                    parent.releaseMouse();
                }
                if (theMatrix[i][j])
                {
                    parent.fill(255);
                }
                else
                {
                    parent.fill(0);
                }
                boolean learningThis = target.equals(learning);
                parent.strokeWeight(learningThis ? 4 : 1);
                parent.stroke(learningThis ? parent.getUiConfig().getActiveColor()
                    : parent.getUiConfig().getForegroundColor());
                parent.rect(x, y, size, size);
                x += size + padding;
            }
        }
        parent.strokeWeight(1);
    }

    /**
     * Picks the cell size so the whole matrix, with its source column and header row, fits in the window next to the
     * buttons on the right. Never larger than MAX_CELL_SIZE, never smaller than MIN_CELL_SIZE (with a lot of rows or
     * columns in a small window, it can then still run off the edge).
     */
    public void updateLayout(int windowWidth, int windowHeight)
    {
        int rows    = getRows();
        int columns = effects + outputs;
        // Width:  SOURCE_X + cell + GRID_GAP_X + columns * cell + (columns - 1) * padding <= width - RIGHT_RESERVED
        // Height: HEADER_Y + cell + HEADER_GAP + rows * cell + (rows - 1) * padding <= height - BOTTOM_MARGIN
        // with padding = cell * PADDING_RATIO
        float byWidth = (windowWidth - RIGHT_RESERVED - SOURCE_X - GRID_GAP_X)
            / (1 + columns + (columns - 1) * PADDING_RATIO);
        float byHeight = (windowHeight - HEADER_Y - HEADER_GAP - BOTTOM_MARGIN)
            / (1 + rows + (rows - 1) * PADDING_RATIO);
        cellSize = Math.max(MIN_CELL_SIZE, Math.min(MAX_CELL_SIZE, (int) Math.min(byWidth, byHeight)));
        padding = Math.max(2, Math.round(cellSize * PADDING_RATIO));
    }

    public void addListener(MatrixListener listener)
    {
        listeners.add(listener);
    }

    public List<SourceSettings> getSourceSettings()
    {
        List<SourceSettings> settings = new ArrayList<>();
        for (SourceWrapper source : sources)
        {
            settings.add(source.getSettings());
        }
        return settings;
    }

    private void drawEffect(LiveControl parent, Effect effect, int x, int y, int w, int h)
    {
        parent.stroke(parent.getUiConfig().getForegroundColor());
        parent.fill(0);
        parent.rect(x, y, w, h);
        effect.display(parent, x, y, w, h);
        parent.noStroke();
        parent.fill(parent.getGuiStrokeColor());
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.textSize(12);
        parent.text(EffectType.of(effect).orElse(EffectType.NONE).getLabel(), x, y + h + 10);
    }

    /**
     * The effect in an effect column, or a pass-through effect for a column that doesn't exist (anymore).
     */
    public Effect getEffect(int column)
    {
        Effect[] theEffectSlots = effectSlots;
        if (column < 0 || column >= theEffectSlots.length)
        {
            return new TrivialEffect();
        }
        return theEffectSlots[column];
    }

    /**
     * Puts an effect in an effect column. Ignored when the column doesn't exist (anymore).
     */
    public void setEffect(int column, Effect effect)
    {
        Effect[] theEffectSlots = effectSlots;
        if (column >= 0 && column < theEffectSlots.length)
        {
            theEffectSlots[column] = Optional.ofNullable(effect).orElse(new TrivialEffect());
        }
    }

    private void drawSources(LiveControl parent)
    {
        int x = SOURCE_X;
        int w = cellSize;
        int h = cellSize;
        int i = 0;
        PGraphics[] visualisations = sourceVisualisation;
        for (SourceWrapper wrapper : sources)
        {
            int y = getRowY(i);
            Source source = wrapper.source;
            // Recreated when the cell size changes
            if (visualisations[i] == null || visualisations[i].width != w || visualisations[i].height != h)
            {
                visualisations[i] = parent.createGraphics(w, h, P3D);
            }
            float arrowY = y + (h - ARROW_SIZE) / 2f;
            parent.image(parent.previousIcon, x - 27, arrowY);
            parent.image(parent.nextIcon, x + w + 7, arrowY);
            if (parent.isMouseClicked())
            {

                if (parent.isMouseOver(x - 27, y, x, y + h))
                {
                    wrapper.previous();
                    parent.releaseMouse();
                }
                if (parent.isMouseOver(x + w, y, x + w + 27, y + h))
                {
                    wrapper.next();
                    parent.releaseMouse();
                }
                if (parent.isMouseOver(x, y, x + w, y + h))
                {
                    wrapper.mouseClicked();
                    parent.releaseMouse();
                }
            }

            PGraphics visualisation = visualisations[i];
            visualisation.beginDraw();
            visualisation.background(0);
            Optional.ofNullable(source)
                    .map(Source::getFrame)
                    .ifPresent(frame -> frame.renderFrame(visualisation, true));
            visualisation.endDraw();
            parent.fill(parent.getUiConfig().getForegroundColor());
            parent.noStroke();
            parent.rect(x - 3, y - 3, w + 6, h + 6, 2);
            parent.image(visualisation, x, y);
            i++;
        }
    }

    private void publish(int i, int j, boolean matrix)
    {
        log("Toggling " + i + " " + j + " " + matrix);
        listeners.forEach(listener -> listener.onUpdate(i, j, matrix));
    }

    /**
     * The type of the effect in every effect column, by name, for the settings.
     */
    public List<String> getEffectTypes()
    {
        List<String> types = new ArrayList<>();
        for (Effect effect : effectSlots)
        {
            types.add(EffectType.of(effect).orElse(EffectType.NONE).name());
        }
        return types;
    }

    private void toggleAndPublish(int i, int j)
    {
        boolean[][] theMatrix = matrix;
        if (isInside(theMatrix, i, j))
        {
            theMatrix[i][j] = !theMatrix[i][j];
            publish(i, j, theMatrix[i][j]);
        }
    }

    /**
     * Switches a cell on when it's off and off when it's on. Coordinates outside the matrix are ignored.
     */
    public void toggle(int row, int column)
    {
        toggleAndPublish(row, column);
    }

    /**
     * Whether a cell is on; false for coordinates outside the matrix.
     */
    public boolean isEnabled(int row, int column)
    {
        boolean[][] theMatrix = matrix;
        return isInside(theMatrix, row, column) && theMatrix[row][column];
    }

    public boolean isFlashMode()
    {
        return flashMode;
    }

    public void setFlashMode(boolean flashMode)
    {
        this.flashMode = flashMode;
    }

    public SourceWrapper getSource(int row)
    {
        return sources[row];
    }

    private static boolean isInside(boolean[][] theMatrix, int row, int column)
    {
        return row >= 0 && row < theMatrix.length && column >= 0 && column < theMatrix[row].length;
    }

    /**
     * Switches a cell on. Coordinates outside the matrix (e.g. a Launchpad pad beyond its current size) are
     * ignored.
     */
    public void enable(int row, int column)
    {
        boolean[][] theMatrix = matrix;
        if (isInside(theMatrix, row, column))
        {
            theMatrix[row][column] = true;
            publish(row, column, true);
        }
    }

    /**
     * Switches a cell off. Coordinates outside the matrix are ignored.
     */
    public void disable(int row, int column)
    {
        boolean[][] theMatrix = matrix;
        if (isInside(theMatrix, row, column))
        {
            theMatrix[row][column] = false;
            publish(row, column, false);
        }
    }

    /**
     * Puts a source in a row. Ignored when the row doesn't exist (anymore).
     */
    public void setSource(int row, SourceWrapper source)
    {
        SourceWrapper[] theSources = sources;
        if (row >= 0 && row < theSources.length)
        {
            theSources[row] = Optional.ofNullable(source).orElse(new EmptySourceWrapper());
        }
    }

    @FunctionalInterface
    private interface CellConsumer
    {
        void accept(int row, int column);

    }

}
