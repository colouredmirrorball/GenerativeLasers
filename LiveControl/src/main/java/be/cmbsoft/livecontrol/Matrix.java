package be.cmbsoft.livecontrol;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.ilda.OptimisationSettings;
import be.cmbsoft.ilda.Optimiser;
import be.cmbsoft.livecontrol.chase.ChaseReceiver;
import be.cmbsoft.livecontrol.fx.Effect;
import be.cmbsoft.livecontrol.fx.TrivialEffect;
import be.cmbsoft.livecontrol.midi.MidiReceiver;
import be.cmbsoft.livecontrol.settings.SourceSettings;
import be.cmbsoft.livecontrol.sources.EmptySourceWrapper;
import be.cmbsoft.livecontrol.sources.Source;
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
public class Matrix implements ChaseReceiver, MidiReceiver.NoteListener
{
    public static final int DEFAULT_ROWS    = 8;
    public static final int DEFAULT_EFFECTS = 4;
    public static final int DEFAULT_OUTPUTS = 4;
    public static final int MIN_ROWS        = 1;
    public static final int MIN_EFFECTS     = 0;
    public static final int MAX_EFFECTS     = 8;
    public static final int MIN_OUTPUTS     = 1;
    public static final int MAX_OUTPUTS     = 8;

    public static final int DEFAULT_PADDING        = 15;
    public static final int DEFAULT_ELEMENT_HEIGHT = 80;
    public static final int DEFAULT_OFFSET_Y       = 200;

    public interface MatrixListener
    {
        void onUpdate(int i, int j, boolean matrix);

    }

    private final Function<Integer, LaserOutputWrapper> outputProvider;
    private final List<Effect>                          modifiers     = new ArrayList<>();
    private final Optimiser                             optimiser;
    private final List<MatrixListener>                  listeners     = new ArrayList<>();
    private final int                                   offsetX       = 250;
    private final int                                   offsetY       = DEFAULT_OFFSET_Y;
    private final int                                   elementWidth  = 80;
    private final int                                   elementHeight = DEFAULT_ELEMENT_HEIGHT;
    private final int                                   padding       = DEFAULT_PADDING;
    private       boolean                               flashMode     = true;

    private final IldaFrame emptyDebugFrame;
    // Everything below depends on the size and is replaced as a whole by resize(). MIDI input arrives on another
    // thread, so methods that index into these take a local copy of the reference first.
    private volatile int                   effects;
    private volatile int                   outputs;
    private volatile SourceWrapper[]       sources;
    private volatile boolean[][]           matrix;
    private volatile PGraphics[]           sourceVisualisation;
    private volatile List<List<IldaPoint>> processedFrames;

    /**
     * Creates a matrix with only empty sources; put the real ones in with {@link #setSource(int, SourceWrapper)}.
     */
    public Matrix(int rows, int effects, int outputs, Function<Integer, LaserOutputWrapper> outputProvider,
        OptimisationSettings optimisationSettings)
    {
        this.outputProvider = outputProvider;
        optimiser = new Optimiser(optimisationSettings);
        IldaPoint ildaPoint = new IldaPoint(0, 0, 0, 1, 1, 1, true);
        emptyDebugFrame = new IldaFrame();
        emptyDebugFrame.getPoints().add(ildaPoint);

        rows = clampRows(rows);
        this.effects = clampEffects(effects);
        this.outputs = clampOutputs(outputs);
        sources = new SourceWrapper[rows];
        for (int i = 0; i < rows; i++)
        {
            sources[i] = new EmptySourceWrapper();
        }
        matrix = new boolean[rows][this.effects + this.outputs];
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

    @Override
    public void noteOn(int channel, int pitch, int velocity)
    {
        int x = 8 - pitch / 10;
        int y = pitch % 10 - 1;
        if (flashMode)
        {
            enable(x, y);
        }
        else
        {
            toggleAndPublish(x, y);
        }
    }

    @Override
    public void noteOff(int channel, int pitch, int velocity)
    {
        int x = 8 - pitch / 10;
        int y = pitch % 10 - 1;
        if (flashMode)
        {
            disable(x, y);
        }
    }

    @Override
    public void controlChange(int channel, int pitch, int velocity)
    {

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
        boolean[][]     newMatrix        = new boolean[newRows][newEffects + newOutputs];
        for (int row = 0; row < newRows; row++)
        {
            if (row < oldSources.length)
            {
                newSources[row] = oldSources[row];
                newVisualisation[row] = sourceVisualisation[row];
                if (Math.min(oldEffects, newEffects) >= 0) System.arraycopy(oldMatrix[row], 0, newMatrix[row], 0,
                    Math.min(oldEffects, newEffects));
                if (Math.min(oldOutputs, newOutputs) >= 0) System.arraycopy(oldMatrix[row], oldEffects + 0,
                    newMatrix[row], newEffects + 0, Math.min(oldOutputs, newOutputs));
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
        sources = newSources;
        sourceVisualisation = newVisualisation;
        processedFrames = emptyFrames(newRows);
        matrix = newMatrix;
        forEachEnabled(newMatrix, (row, column) -> publish(row, column, true));
        log("Matrix resized to " + newRows + " rows, " + newEffects + " effects and " + newOutputs + " outputs");
    }

    @Override
    public void deactivate(int x, int y)
    {
        disable(x, y);
    }

    @Override
    public void activate(int x, int y)
    {
        enable(x, y);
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

    public void update()
    {
        // Local copies: a consistent view, even if resize() is called halfway
        SourceWrapper[]       theSources         = sources;
        boolean[][]           theMatrix          = matrix;
        List<List<IldaPoint>> theProcessedFrames = processedFrames;
        int                   theEffects         = effects;
        int                   theOutputs         = outputs;

        for (SourceWrapper source : theSources)
        {
            Optional.ofNullable(source).map(s -> s.source).ifPresent(Source::update);
        }
        // Go over every source
        for (int sourceIndex = 0; sourceIndex < theSources.length; sourceIndex++)
        {

            List<IldaPoint> points = Optional.ofNullable(theSources[sourceIndex])
                                             .map(SourceWrapper::getFrame)
                                             .map(IldaFrame::getCopyOnWritePoints)
                                             .orElse(new ArrayList<>());
            for (int modifierIndex = 0; modifierIndex < theEffects; modifierIndex++)
            {
                if (theMatrix[sourceIndex][modifierIndex])
                {
                    points = getModifier(modifierIndex).apply(points);
                }
            }
            theProcessedFrames.set(sourceIndex, points);
        }
        // For all outputs
        for (int outputIndex = theEffects; outputIndex < theEffects + theOutputs; outputIndex++)
        {
//            List<IldaPoint> frame = null;//emptyDebugFrame.getPoints();
            List<IldaPoint> frame = emptyDebugFrame.getCopyOnWritePoints();
            for (int sourceIndex = 0; sourceIndex < theSources.length; sourceIndex++)
            {

                if (theMatrix[sourceIndex][outputIndex])
                {
                    List<IldaPoint> processedPoints = theProcessedFrames.get(sourceIndex);
                    if (frame == null)
                    {
                        frame = processedPoints;
                    }
                    else
                    {
                        if (!processedPoints.isEmpty())
                        {
                            IldaPoint firstPoint = processedPoints.getFirst();
                            IldaPoint duplicateFirst = new IldaPoint(firstPoint);
                            duplicateFirst.setBlanked(true);
                            frame.add(duplicateFirst);
                            frame.addAll(processedPoints);
                        }
                    }
                }
            }
            if (frame == null)
            {
                frame = List.of();
            }
            frame = optimiser.optimiseSegment(new CopyOnWriteArrayList<>(frame));
            outputProvider.apply(outputIndex - theEffects).project(frame);
        }
    }

    public void display(LiveControl parent)
    {
        drawSources(parent);
        int x = offsetX + 150;
        int y = offsetY - 120;
        for (int i = 0; i < effects; i++)
        {
            if (i < modifiers.size())
            {
                Effect modifier = modifiers.get(i);
                drawModifier(parent, modifier, x, y, elementWidth, elementHeight);
            }
            x += elementWidth + padding;
        }
        for (int i = 0; i < outputs; i++)
        {
            LaserOutputWrapper output = outputProvider.apply(i);
            output.display(parent, x, y, elementWidth, elementHeight);
            x += elementWidth + padding;
        }
        x = offsetX + 150;
        y = offsetY;
        parent.stroke(parent.getUiConfig().getForegroundColor());
        boolean[][] theMatrix = matrix;
        for (int i = 0; i < theMatrix.length; i++)
        {
            for (int j = 0; j < theMatrix[i].length; j++)
            {
                if (parent.isMouseClicked() && parent.isMouseOver(x, y, x + elementWidth, y + elementHeight))
                {
                    toggleAndPublish(i, j);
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
                parent.rect(x, y, elementWidth, elementHeight);
                x += elementWidth + 15;
            }
            x = offsetX + 150;
            y += elementHeight + 15;
        }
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

    private Effect getModifier(int modifierIndex)
    {
        if (modifiers.size() <= modifierIndex)
        {
            return new TrivialEffect();
        }
        return modifiers.get(modifierIndex);
    }

    private void drawSources(LiveControl parent)
    {
        int x = offsetX;
        int y = offsetY;
        int w = elementWidth;
        int h = elementHeight;
        int i = 0;
        PGraphics[] visualisations = sourceVisualisation;
        for (SourceWrapper wrapper : sources)
        {
            Source source = wrapper.source;
            if (visualisations[i] == null)
            {
                visualisations[i] = parent.createGraphics(w, h, P3D);
            }
            parent.image(parent.previousIcon, x - 27, y + 30);
            parent.image(parent.nextIcon, x + w + 7, y + 30);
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
            y += h + padding;
            i++;
        }
    }

    private void publish(int i, int j, boolean matrix)
    {
        log("Toggling " + i + " " + j + " " + matrix);
        listeners.forEach(listener -> listener.onUpdate(i, j, matrix));
    }

    private void drawModifier(LiveControl parent, Effect modifier, int x, int y, int w, int h)
    {
        modifier.display(parent, x, y, w, h);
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
     * Switches a cell on. Coordinates outside the matrix (e.g. a Launchpad pad or chase step beyond its current
     * size) are ignored.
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
