package be.cmbsoft.livecontrol.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.OutputManager;
import be.cmbsoft.livecontrol.actions.ChangeOutputSlotsAction;
import be.cmbsoft.livecontrol.actions.MappingEditAction;
import be.cmbsoft.livecontrol.mapping.AnimationPath;
import be.cmbsoft.livecontrol.mapping.BlendMode;
import be.cmbsoft.livecontrol.mapping.DarkZone;
import be.cmbsoft.livecontrol.mapping.Homography;
import be.cmbsoft.livecontrol.mapping.MappingSettings;
import be.cmbsoft.livecontrol.mapping.OutputPlacement;
import be.cmbsoft.livecontrol.mapping.PathRenderer;
import be.cmbsoft.livecontrol.mapping.ProjectionMapper;
import be.cmbsoft.livecontrol.mapping.QuadGeometry;
import be.cmbsoft.livecontrol.mapping.Region;
import be.cmbsoft.livecontrol.mapping.ScenePoint;
import be.cmbsoft.livecontrol.mapping.TestPattern;
import cmbsoft.cgui.widgets.Scrollbar;
import processing.core.PApplet;
import processing.core.PConstants;
import processing.core.PImage;
import processing.event.KeyEvent;
import processing.event.MouseEvent;

/**
 * The Mapping tab: where the lasers are in the scene, what they show while they're set up, where they must never
 * shine and the paths animations follow.
 * <p>
 * On the left, the outputs (with buttons to map them into the scene and to show a test pattern), the scene's settings,
 * the dark zones and the animation paths. Whatever is selected there opens up to show its settings. On the right, the
 * scene: drag an output's corners to where its frame lands, draw zones and paths, and watch what the lasers draw.
 * <p>
 * Draws itself and handles its own mouse input; call {@link #draw()} every frame the tab is shown, and pass on mouse
 * wheel and key events. Every change can be undone.
 */
public class MappingPanel
{
    private static final int       LEFT_X          = 20;
    private static final int       LEFT_WIDTH      = 440;
    private static final int       TOP             = 88;
    private static final int       BOTTOM_MARGIN   = 12;
    private static final int       VIEW_X          = LEFT_X + LEFT_WIDTH + 24;
    private static final int       RIGHT_MARGIN    = 20;
    private static final int       TOOLBAR_HEIGHT  = 40;
    private static final int       VIEW_Y          = TOP + TOOLBAR_HEIGHT + 10;
    private static final int       STATUS_HEIGHT   = 26;
    private static final int       ROW_HEIGHT      = 44;
    private static final int       SMALL_HEIGHT    = 32;
    private static final int       GAP             = 6;
    private static final int       SECTION_GAP     = 22;
    private static final int       INDENT          = 14;
    private static final int       PADDING         = 10;
    // Handles: drawn this size, grabbed within this distance, in pixels
    private static final int       HANDLE_SIZE     = 14;
    private static final int       GRAB_RADIUS     = 14;
    private static final int       LINE_GRAB       = 8;
    private static final int       WARNING         = 0xFFDC7850;
    private static final int       ZONE_COLOUR     = 0xFFE03030;
    private static final int       GREEN           = 0xFF00DC00;
    private static final int       RED             = 0xFFDC0000;
    private static final int[]     PATH_COLOURS    = {0x00FF40, 0x00E0FF, 0x3060FF, 0xFF30FF, 0xFF2020, 0xFFB000,
        0xFFFF30, 0xFFFFFF};
    private static final float[][] ASPECTS         = {{16, 9}, {4, 3}, {1, 1}, {21, 9}};
    // Changes made with the arrow keys or the mouse wheel this soon after each other are undone in one go
    private static final int       CONTINUOUS_EDIT = 1500;
    private static final int       MESSAGE_TIME    = 5000;
    private final LiveControl              parent;
    private final ProjectionMapper         mapper;
    private final OutputManager            outputManager;
    private final Scrollbar                scrollbar;
    // The test pattern every output had last, so switching its test on again brings that one back
    private final Map<String, TestPattern> lastPatterns = new HashMap<>();
    private final List<ScenePoint>         drawing      = new ArrayList<>();
    private Kind    selected      = Kind.NONE;
    private String  selectedOutput;
    private int     selectedIndex = -1;
    // The corner or vertex that was grabbed last, which the arrow keys move; -1 to move it all
    private int     activeHandle  = -1;
    private Tool    tool          = Tool.SELECT;
    private Drag    drag          = Drag.NONE;
    private String  dragBefore;
    private float   grabX;
    private float   grabY;
    private boolean wasPressed;
    private float   lastSceneX;
    private float   lastSceneY;
    private float   lastMouseX;
    private float   lastMouseY;
    // What the view shows
    private boolean showLive     = true;
    private boolean showCoverage = true;
    private boolean showGrid     = true;
    private boolean showPreview  = true;
    private float   zoom         = 1;
    private float   panX;
    private float   panY;
    // The view's layout this frame, see layout()
    private float viewX;
    private float viewY;
    private float viewWidth;
    private float viewHeight;
    private float centreX;
    private float centreY;
    private float pixelsPerX;
    private float pixelsPerY;
    // What can be lit, as it was at the start of this frame: for drawing, which asks a lot
    private ProjectionMapper.LitArea litArea;
    private float                    contentHeight;
    private MappingEditAction        continuousEdit;
    private int                      continuousEditTime;
    private String                   message;
    private int                      messageUntil;
    private PImage                   background;
    private String                   backgroundPath;
    public MappingPanel(LiveControl parent, ProjectionMapper mapper, OutputManager outputManager)
    {
        this.parent = parent;
        this.mapper = mapper;
        this.outputManager = outputManager;
        scrollbar = new Scrollbar(parent).setWheelStep(ROW_HEIGHT * 2f);
    }

    private static String freeName(String prefix, List<String> taken)
    {
        int number = taken.size() + 1;
        while (taken.contains(prefix + number))
        {
            number++;
        }
        return prefix + number;
    }

    private static float distanceToSegment(float px, float py, float ax, float ay, float bx, float by)
    {
        float dx     = bx - ax;
        float dy     = by - ay;
        float length = dx * dx + dy * dy;
        float t      = length == 0 ? 0 : Math.clamp(((px - ax) * dx + (py - ay) * dy) / length, 0f, 1f);
        return PApplet.dist(px, py, ax + t * dx, ay + t * dy);
    }

    private static String blendDescription(BlendMode mode)
    {
        return switch (mode)
        {
            case FEATHER -> "Overlapping lasers fade into each other: a soft seam. Needs analog colour modulation.";
            case SPLIT -> "Every point is drawn by one laser: full brightness, with a hard seam in the overlap.";
            case ADDITIVE -> "Every laser draws all it covers: overlaps get brighter, colours mix.";
        };
    }

    private static int nextBeatStep(int current, int direction)
    {
        int[] steps = AnimationPath.BEAT_STEPS;
        if (direction > 0)
        {
            for (int step : steps)
            {
                if (step > current)
                {
                    return step;
                }
            }
            return steps[steps.length - 1];
        }
        for (int i = steps.length - 1; i >= 0; i--)
        {
            if (steps[i] < current)
            {
                return steps[i];
            }
        }
        return steps[0];
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Frame

    /**
     * An RGB colour with full alpha: Processing takes colours without it below 256 for greys.
     */
    private static int argb(int rgb)
    {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    public void draw()
    {
        validateSelection();
        layout();
        handleMouse();
        litArea = mapper.getLitArea();
        boolean        clicked = parent.isMouseClicked();
        List<Runnable> actions = new ArrayList<>();
        drawToolbar(clicked, actions);
        drawScene();
        drawStatus();
        drawLeft(clicked, actions);
        actions.forEach(Runnable::run);
    }

    /**
     * Forgets a selection that no longer exists, e.g. after undoing the zone's creation.
     */
    private void validateSelection()
    {
        switch (selected)
        {
            case OUTPUT ->
            {
                if (!outputManager.getMappableIds().contains(selectedOutput))
                {
                    select(Kind.NONE, null, -1);
                }
                else if (activeHandle >= 4)
                {
                    activeHandle = -1;
                }
            }
            case ZONE, PATH ->
            {
                List<ScenePoint> points = selectedPoints();
                if (points == null)
                {
                    select(Kind.NONE, null, -1);
                }
                else if (activeHandle >= points.size())
                {
                    activeHandle = -1;
                }
            }
            case NONE ->
            {
                // Nothing to check
            }
        }
    }

    private void select(Kind kind, String output, int index)
    {
        if (kind != selected || !Objects.equals(output, selectedOutput) || index != selectedIndex)
        {
            activeHandle = -1;
        }
        selected = kind;
        selectedOutput = output;
        selectedIndex = index;
    }

    private AnimationPath selectedPath()
    {
        return selected == Kind.PATH && selectedPoints() != null ? settings().getPaths().get(selectedIndex) : null;
    }

    private boolean selectedIsClosed()
    {
        AnimationPath path = selectedPath();
        return selected == Kind.ZONE || (path != null && path.isClosed());
    }

    private float screenX(float x)
    {
        return centreX + x * pixelsPerX;
    }

    private float screenY(float y)
    {
        return centreY - y * pixelsPerY;
    }

    /**
     * Makes a change undoable: it's put on the undo stack when it changed anything.
     */
    private void edit(Runnable change)
    {
        String before = mapper.snapshot();
        change.run();
        String after = mapper.snapshot();
        if (!after.equals(before))
        {
            continuousEdit = null;
            parent.recordAction(new MappingEditAction(mapper, before, after));
        }
    }

    private void flash(String text)
    {
        message = text;
        messageUntil = parent.millis() + MESSAGE_TIME;
    }

    private void handleMouse()
    {
        boolean pressed = parent.isMousePressed();
        boolean start   = pressed && !wasPressed;
        boolean end     = !pressed && wasPressed;
        wasPressed = pressed;
        float mouseX = parent.mouseX;
        float mouseY = parent.mouseY;
        float x      = sceneX(mouseX);
        float y      = sceneY(mouseY);
        if (start && inView(mouseX, mouseY))
        {
            press(x, y, mouseX, mouseY, parent.mouseButton);
        }
        else if (pressed && drag != Drag.NONE)
        {
            dragTo(x, y, mouseX, mouseY);
        }
        if (end)
        {
            release();
        }
        // After panning the view moved: the scene position under the mouse is a new one
        lastSceneX = sceneX(mouseX);
        lastSceneY = sceneY(mouseY);
        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    private void press(float x, float y, float mouseX, float mouseY, int button)
    {
        if (tool != Tool.SELECT)
        {
            if (button == PConstants.RIGHT)
            {
                finishDrawing();
            }
            else if (button == PConstants.LEFT)
            {
                addDrawingPoint(x, y, mouseX, mouseY);
            }
            return;
        }
        if (button == PConstants.RIGHT)
        {
            rightPress(x, y, mouseX, mouseY);
            return;
        }
        if (button != PConstants.LEFT)
        {
            drag = Drag.PAN;
            return;
        }
        dragBefore = mapper.snapshot();

        // Handles of what's selected come first
        if (selected == Kind.OUTPUT)
        {
            List<ScenePoint> corners = mapper.getPlacement(selectedOutput).getCorners();
            int              corner  = handleAt(corners, mouseX, mouseY);
            if (corner >= 0)
            {
                grab(Drag.CORNER, corner, corners.get(corner), x, y);
                return;
            }
        }
        List<ScenePoint> points = selectedPoints();
        if (points != null)
        {
            int vertex = handleAt(points, mouseX, mouseY);
            if (vertex >= 0)
            {
                grab(Drag.VERTEX, vertex, points.get(vertex), x, y);
                return;
            }
        }
        // Then paths (thin, so hard to hit otherwise), zones and outputs, top to bottom
        List<AnimationPath> paths = settings().getPaths();
        for (int i = paths.size() - 1; i >= 0; i--)
        {
            AnimationPath path = paths.get(i);
            if (edgeAt(path.getPoints(), path.isClosed(), mouseX, mouseY, LINE_GRAB) >= 0)
            {
                select(Kind.PATH, null, i);
                drag = Drag.SHAPE;
                return;
            }
        }
        List<DarkZone> zones = settings().getDarkZones();
        for (int i = zones.size() - 1; i >= 0; i--)
        {
            if (zones.get(i).toRegion().contains(x, y))
            {
                select(Kind.ZONE, null, i);
                drag = Drag.SHAPE;
                return;
            }
        }
        String output = outputAt(x, y);
        if (output != null)
        {
            select(Kind.OUTPUT, output, -1);
            drag = Drag.OUTPUT;
            return;
        }
        select(Kind.NONE, null, -1);
        drag = Drag.PAN;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Editing

    private void grab(Drag kind, int handle, ScenePoint point, float x, float y)
    {
        drag = kind;
        activeHandle = handle;
        // Grabbed where the mouse is on the handle, so it doesn't jump to the mouse
        grabX = point.getX() - x;
        grabY = point.getY() - y;
    }

    /**
     * The output under a scene position: the selected one if it's there, otherwise the one drawn on top.
     */
    private String outputAt(float x, float y)
    {
        if (selected == Kind.OUTPUT && Region.polygon(mapper.getPlacement(selectedOutput).getFlatCorners())
                                             .contains(x, y))
        {
            return selectedOutput;
        }
        List<ProjectionMapper.Mapped> mapped = mapper.getMappedOutputs();
        for (int i = mapped.size() - 1; i >= 0; i--)
        {
            if (mapped.get(i).area().contains(x, y))
            {
                return mapped.get(i).id();
            }
        }
        return null;
    }

    /**
     * Right-click: on a corner of the selected zone or path, removes it; on one of its edges, adds a corner there.
     * Anywhere else, drags the view.
     */
    private void rightPress(float x, float y, float mouseX, float mouseY)
    {
        List<ScenePoint> points = selectedPoints();
        if (points != null)
        {
            int     minimum = selected == Kind.ZONE ? 3 : 2;
            int     vertex  = handleAt(points, mouseX, mouseY);
            boolean isPath  = selected == Kind.PATH;
            if (vertex >= 0)
            {
                if (points.size() > minimum)
                {
                    edit(() -> points.remove(vertex));
                    activeHandle = -1;
                }
                else
                {
                    flash((isPath ? "A path" : "A zone") + " needs at least " + minimum + " points.");
                }
                return;
            }
            int edge = edgeAt(points, selectedIsClosed(), mouseX, mouseY, LINE_GRAB);
            if (edge >= 0)
            {
                if (isPath && !mapper.isLit(x, y))
                {
                    flash("Paths stay in the lit part of the scene.");
                    return;
                }
                edit(() -> points.add(edge + 1, new ScenePoint(x, y)));
                activeHandle = edge + 1;
                return;
            }
        }
        drag = Drag.PAN;
    }

    private void dragTo(float x, float y, float mouseX, float mouseY)
    {
        float dx = x - lastSceneX;
        float dy = y - lastSceneY;
        switch (drag)
        {
            case CORNER -> QuadGeometry.moveCorner(mapper.getPlacement(selectedOutput).getCorners(), activeHandle,
                clampScene(x + grabX), clampScene(y + grabY));
            case OUTPUT -> translate(mapper.getPlacement(selectedOutput).getCorners(), dx, dy, false);
            case VERTEX ->
            {
                List<ScenePoint> points = selectedPoints();
                float            tx     = clampScene(x + grabX);
                float            ty     = clampScene(y + grabY);
                if (points != null && (selected == Kind.ZONE || mapper.isLit(tx, ty)))
                {
                    points.get(activeHandle).set(tx, ty);
                }
            }
            case SHAPE ->
            {
                List<ScenePoint> points = selectedPoints();
                if (points != null)
                {
                    translate(points, dx, dy, selected == Kind.PATH);
                }
            }
            case PAN ->
            {
                panX -= (mouseX - lastMouseX) / pixelsPerX;
                panY += (mouseY - lastMouseY) / pixelsPerY;
                layout();
            }
            case NONE ->
            {
                // Nothing being dragged
            }
        }
    }

    private void release()
    {
        if (drag != Drag.NONE && drag != Drag.PAN && dragBefore != null)
        {
            String after = mapper.snapshot();
            if (!after.equals(dragBefore))
            {
                continuousEdit = null;
                parent.recordAction(new MappingEditAction(mapper, dragBefore, after));
            }
        }
        drag = Drag.NONE;
        dragBefore = null;
    }

    /**
     * Moves points; when they must stay lit (a path) and some wouldn't be, none of them move.
     */
    private void translate(List<ScenePoint> points, float dx, float dy, boolean keepLit)
    {
        if (keepLit)
        {
            ProjectionMapper.LitArea area = mapper.getLitArea();
            for (ScenePoint point : points)
            {
                if (!area.contains(point.getX() + dx, point.getY() + dy))
                {
                    return;
                }
            }
        }
        for (ScenePoint point : points)
        {
            point.set(clampScene(point.getX() + dx), clampScene(point.getY() + dy));
        }
    }

    private void addDrawingPoint(float x, float y, float mouseX, float mouseY)
    {
        boolean nearFirst = drawing.size() >= 3 && PApplet.dist(mouseX, mouseY, screenX(drawing.getFirst().getX()),
            screenY(drawing.getFirst().getY())) <= GRAB_RADIUS;
        if (nearFirst)
        {
            finishDrawing(true);
            return;
        }
        if (tool == Tool.DRAW_PATH && !mapper.isLit(x, y))
        {
            flash("Paths go in the lit part of the scene: where a mapped output shines, outside the dark zones.");
            return;
        }
        drawing.add(new ScenePoint(x, y));
    }

    private void finishDrawing()
    {
        finishDrawing(false);
    }

    /**
     * Turns what was drawn into a zone or a path, when there's enough of it, and goes back to selecting.
     *
     * @param closed whether the drawing was closed by clicking its first point (zones are always closed)
     */
    private void finishDrawing(boolean closed)
    {
        List<ScenePoint> points = new ArrayList<>(drawing);
        drawing.clear();
        Tool finished = tool;
        tool = Tool.SELECT;
        if (finished == Tool.DRAW_ZONE)
        {
            if (points.size() < 3)
            {
                flash("A zone needs at least 3 corners.");
                return;
            }
            edit(() -> settings().getDarkZones().add(new DarkZone(freeName("Zone ",
                settings().getDarkZones().stream().map(DarkZone::getName).toList()), points)));
            select(Kind.ZONE, null, settings().getDarkZones().size() - 1);
        }
        else if (finished == Tool.DRAW_PATH)
        {
            if (points.size() < 2)
            {
                flash("A path needs at least 2 points.");
                return;
            }
            edit(() ->
            {
                AnimationPath path = new AnimationPath(freeName("Path ",
                    settings().getPaths().stream().map(AnimationPath::getName).toList()), points);
                path.setClosed(closed);
                path.setColour(PATH_COLOURS[settings().getPaths().size() % PATH_COLOURS.length]);
                settings().getPaths().add(path);
            });
            select(Kind.PATH, null, settings().getPaths().size() - 1);
        }
    }

    private void startDrawing(Tool drawTool)
    {
        drawing.clear();
        tool = drawTool;
        select(Kind.NONE, null, -1);
        if (drawTool == Tool.DRAW_PATH && mapper.getMappedOutputs().isEmpty())
        {
            flash("Nothing is lit yet: map an output into the scene first, paths go where outputs shine.");
        }
    }

    private void cancelDrawing()
    {
        drawing.clear();
        tool = Tool.SELECT;
    }

    /**
     * A dark zone in the middle of the view, to drag into place.
     */
    private void addBoxZone()
    {
        float x = sceneX(viewX + viewWidth / 2);
        float y = sceneY(viewY + viewHeight / 2);
        float w = 0.15f;
        float h = 0.15f * settings().getSceneAspect();
        edit(() -> settings().getDarkZones().add(new DarkZone(freeName("Zone ",
            settings().getDarkZones().stream().map(DarkZone::getName).toList()), List.of(new ScenePoint(x - w, y + h),
            new ScenePoint(x + w, y + h), new ScenePoint(x + w, y - h), new ScenePoint(x - w, y - h)))));
        select(Kind.ZONE, null, settings().getDarkZones().size() - 1);
    }

    /**
     * The handle (corner or vertex) under the mouse, the closest one when several are; -1 when there's none.
     */
    private int handleAt(List<ScenePoint> points, float mouseX, float mouseY)
    {
        int   closest  = -1;
        float distance = GRAB_RADIUS;
        for (int i = 0; i < points.size(); i++)
        {
            float d = PApplet.dist(mouseX, mouseY, screenX(points.get(i).getX()), screenY(points.get(i).getY()));
            if (d <= distance)
            {
                closest = i;
                distance = d;
            }
        }
        return closest;
    }

    /**
     * The edge (from point i to i + 1) within a distance of the mouse, the closest; -1 when there's none.
     */
    private int edgeAt(List<ScenePoint> points, boolean closed, float mouseX, float mouseY, float within)
    {
        int   closest  = -1;
        float distance = within;
        int   edges    = closed ? points.size() : points.size() - 1;
        for (int i = 0; i < edges; i++)
        {
            ScenePoint a = points.get(i);
            ScenePoint b = points.get((i + 1) % points.size());
            float d = distanceToSegment(mouseX, mouseY, screenX(a.getX()), screenY(a.getY()), screenX(b.getX()),
                screenY(b.getY()));
            if (d <= distance)
            {
                closest = i;
                distance = d;
            }
        }
        return closest;
    }

    /**
     * Enter finishes a zone or path being drawn, Backspace takes its last point back. Delete removes the selected
     * corner of a zone or path, or the zone or path. The arrow keys nudge the selection by a pixel, ten with Shift.
     *
     * @return whether the key was used
     */
    public boolean keyPressed(char key, int keyCode, KeyEvent event)
    {
        boolean modifier = event != null && (event.isControlDown() || event.isMetaDown() || event.isAltDown());
        if (modifier)
        {
            return false;
        }
        if (key == PConstants.ENTER || key == PConstants.RETURN)
        {
            if (tool != Tool.SELECT)
            {
                finishDrawing();
                return true;
            }
            return false;
        }
        if (key == PConstants.BACKSPACE && tool != Tool.SELECT)
        {
            if (!drawing.isEmpty())
            {
                drawing.removeLast();
            }
            return true;
        }
        if (key == PConstants.DELETE)
        {
            deleteSelection();
            return true;
        }
        if (key == PConstants.CODED && (keyCode == PConstants.LEFT || keyCode == PConstants.RIGHT
            || keyCode == PConstants.UP || keyCode == PConstants.DOWN))
        {
            float step = event != null && event.isShiftDown() ? 10 : 1;
            float dx = keyCode == PConstants.LEFT ? -step / pixelsPerX : keyCode == PConstants.RIGHT
                ? step / pixelsPerX : 0;
            float dy = keyCode == PConstants.DOWN ? -step / pixelsPerY : keyCode == PConstants.UP ? step / pixelsPerY
                : 0;
            nudge(dx, dy);
            return true;
        }
        return false;
    }

    private void nudge(float dx, float dy)
    {
        switch (selected)
        {
            case OUTPUT ->
            {
                List<ScenePoint> corners = mapper.getPlacement(selectedOutput).getCorners();
                continuousEdit(() ->
                {
                    if (activeHandle >= 0)
                    {
                        ScenePoint corner = corners.get(activeHandle);
                        QuadGeometry.moveCorner(corners, activeHandle, corner.getX() + dx, corner.getY() + dy);
                    }
                    else
                    {
                        translate(corners, dx, dy, false);
                    }
                });
            }
            case ZONE, PATH ->
            {
                List<ScenePoint> points = selectedPoints();
                boolean          isPath = selected == Kind.PATH;
                continuousEdit(() ->
                {
                    if (activeHandle >= 0)
                    {
                        translate(List.of(points.get(activeHandle)), dx, dy, isPath);
                    }
                    else
                    {
                        translate(points, dx, dy, isPath);
                    }
                });
            }
            case NONE ->
            {
                // Nothing to move
            }
        }
    }

    private void deleteSelection()
    {
        List<ScenePoint> points = selectedPoints();
        if (points == null)
        {
            return;
        }
        int minimum = selected == Kind.ZONE ? 3 : 2;
        if (activeHandle >= 0 && points.size() > minimum)
        {
            int vertex = activeHandle;
            edit(() -> points.remove(vertex));
            activeHandle = -1;
            return;
        }
        int index = selectedIndex;
        if (selected == Kind.ZONE)
        {
            edit(() -> settings().getDarkZones().remove(index));
        }
        else
        {
            edit(() -> settings().getPaths().remove(index));
        }
        select(Kind.NONE, null, -1);
    }

    /**
     * Over the list on the left: scrolls it. Over the scene: zooms in and out around the mouse; with Shift, scales
     * the selection, with Ctrl, turns it.
     */
    public void mouseWheel(MouseEvent event)
    {
        int   count  = event.getCount();
        float mouseX = parent.mouseX;
        float mouseY = parent.mouseY;
        if (scrollbar.isOver(mouseX, mouseY))
        {
            scrollbar.mouseWheel(count);
            return;
        }
        if (!inView(mouseX, mouseY) || count == 0)
        {
            return;
        }
        List<ScenePoint> points = selected == Kind.OUTPUT ? mapper.getPlacement(selectedOutput).getCorners()
            : selectedPoints();
        boolean isPath = selected == Kind.PATH;
        if (points != null && event.isShiftDown())
        {
            float scale = (float) Math.pow(0.97, count);
            continuousEdit(() -> transform(points, scale, 0, isPath));
            return;
        }
        if (points != null && (event.isControlDown() || event.isMetaDown()))
        {
            continuousEdit(() -> transform(points, 1, -count * 0.5f, isPath));
            return;
        }
        float beforeX = sceneX(mouseX);
        float beforeY = sceneY(mouseY);
        zoom = Math.clamp(zoom * (float) Math.pow(1.1, -count), 0.25f, 40f);
        layout();
        panX += beforeX - sceneX(mouseX);
        panY += beforeY - sceneY(mouseY);
        layout();
    }

    private boolean inView(float x, float y)
    {
        return x >= viewX && x < viewX + viewWidth && y >= viewY && y < viewY + viewHeight;
    }

    /**
     * The points of the selected zone or path, null when neither is selected (or it's gone).
     */
    private List<ScenePoint> selectedPoints()
    {
        if (selected == Kind.ZONE && selectedIndex >= 0 && selectedIndex < settings().getDarkZones().size())
        {
            return settings().getDarkZones().get(selectedIndex).getPoints();
        }
        if (selected == Kind.PATH && selectedIndex >= 0 && selectedIndex < settings().getPaths().size())
        {
            return settings().getPaths().get(selectedIndex).getPoints();
        }
        return null;
    }

    /**
     * Like {@link #edit(Runnable)}, but changes that follow each other quickly (holding an arrow key, turning the
     * mouse wheel) are undone together.
     */
    private void continuousEdit(Runnable change)
    {
        boolean extend = continuousEdit != null && parent.isLastAction(continuousEdit)
            && parent.millis() - continuousEditTime < CONTINUOUS_EDIT;
        if (extend)
        {
            change.run();
            continuousEdit.setAfter(mapper.snapshot());
            parent.markSettingsChanged();
        }
        else
        {
            String before = mapper.snapshot();
            change.run();
            String after = mapper.snapshot();
            if (!after.equals(before))
            {
                continuousEdit = new MappingEditAction(mapper, before, after);
                parent.recordAction(continuousEdit);
            }
        }
        continuousEditTime = parent.millis();
    }

    /**
     * Turns and scales points around their middle, as they look on screen (so turning doesn't squash them). When they
     * must stay lit (a path) and some wouldn't be, nothing happens.
     */
    private void transform(List<ScenePoint> points, float scale, float degrees, boolean keepLit)
    {
        if (points.isEmpty())
        {
            return;
        }
        float aspect = settings().getSceneAspect();
        float cx     = 0;
        float cy     = 0;
        for (ScenePoint point : points)
        {
            cx += point.getX() / points.size();
            cy += point.getY() / points.size();
        }
        double                   angle  = Math.toRadians(degrees);
        float                    cos    = (float) Math.cos(angle);
        float                    sin    = (float) Math.sin(angle);
        float[]                  result = new float[points.size() * 2];
        ProjectionMapper.LitArea area   = mapper.getLitArea();
        for (int i = 0; i < points.size(); i++)
        {
            float dx = (points.get(i).getX() - cx) * aspect;
            float dy = points.get(i).getY() - cy;
            result[2 * i] = cx + (dx * cos - dy * sin) * scale / aspect;
            result[2 * i + 1] = cy + (dx * sin + dy * cos) * scale;
            if (keepLit && !area.contains(result[2 * i], result[2 * i + 1]))
            {
                return;
            }
        }
        for (int i = 0; i < points.size(); i++)
        {
            points.get(i).set(clampScene(result[2 * i]), clampScene(result[2 * i + 1]));
        }
    }

    private float sceneX(float x)
    {
        return (x - centreX) / pixelsPerX;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Keyboard and mouse wheel

    private float sceneY(float y)
    {
        return (centreY - y) / pixelsPerY;
    }

    private void layout()
    {
        viewX = VIEW_X;
        viewY = VIEW_Y;
        viewWidth = Math.max(200, parent.width - VIEW_X - RIGHT_MARGIN);
        viewHeight = Math.max(200, parent.height - BOTTOM_MARGIN - STATUS_HEIGHT - 8 - VIEW_Y);
        float aspect   = settings().getSceneAspect();
        float fitWidth = Math.min(viewWidth, viewHeight * aspect) * 0.9f;
        pixelsPerX = fitWidth / 2 * zoom;
        pixelsPerY = pixelsPerX / aspect;
        centreX = viewX + viewWidth / 2 - panX * pixelsPerX;
        centreY = viewY + viewHeight / 2 + panY * pixelsPerY;
    }

    private MappingSettings settings()
    {
        return mapper.getSettings();
    }

    private static float clampScene(float value)
    {
        return Math.clamp(value, -3f, 3f);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Toolbar and status

    private void drawToolbar(boolean clicked, List<Runnable> actions)
    {
        float x = viewX;
        float y = TOP;
        float h = TOOLBAR_HEIGHT;
        if (button("Select", x, y, 90, h, clicked, tool == Tool.SELECT, true))
        {
            actions.add(this::cancelDrawing);
        }
        x += 90 + GAP;
        if (button("Draw zone", x, y, 120, h, clicked, tool == Tool.DRAW_ZONE, true))
        {
            actions.add(() -> startDrawing(Tool.DRAW_ZONE));
        }
        x += 120 + GAP;
        if (button("Draw path", x, y, 120, h, clicked, tool == Tool.DRAW_PATH, true))
        {
            actions.add(() -> startDrawing(Tool.DRAW_PATH));
        }
        x += 120 + 24;

        if (tool != Tool.SELECT)
        {
            if (button("Finish", x, y, 90, h, clicked, false, true))
            {
                actions.add(this::finishDrawing);
            }
            x += 90 + GAP;
            if (button("Cancel", x, y, 90, h, clicked, false, true))
            {
                actions.add(this::cancelDrawing);
            }
            x += 90 + 16;
            parent.fill(parent.getUiConfig().getFontColor(), 200);
            parent.textFont(parent.getFont(16));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            String what = tool == Tool.DRAW_ZONE ? "Click the corners of the zone" : "Click the points of the path";
            parent.text(fit(what + ". Click the first point again or press Enter to finish; Backspace takes a "
                + "point back, right-click finishes.", viewX + viewWidth - x), x, y + h / 2);
            return;
        }

        if (button("Live", x, y, 70, h, clicked, showLive, true))
        {
            actions.add(() -> showLive = !showLive);
        }
        x += 70 + GAP;
        if (button("Coverage", x, y, 110, h, clicked, showCoverage, true))
        {
            actions.add(() -> showCoverage = !showCoverage);
        }
        x += 110 + GAP;
        if (button("Grid", x, y, 70, h, clicked, showGrid, true))
        {
            actions.add(() -> showGrid = !showGrid);
        }
        x += 70 + GAP;
        if (button("Preview", x, y, 100, h, clicked, showPreview, true))
        {
            actions.add(() -> showPreview = !showPreview);
        }
        x += 100 + GAP;
        if (button("Fit view", x, y, 100, h, clicked, false, true))
        {
            actions.add(() ->
            {
                zoom = 1;
                panX = 0;
                panY = 0;
            });
        }
        if (mapper.hasTestPatterns())
        {
            float w = 160;
            if (button("All tests off", viewX + viewWidth - w, y, w, h, clicked, true, true))
            {
                actions.add(mapper::stopAllTestPatterns);
            }
        }
    }

    private void drawStatus()
    {
        float y = viewY + viewHeight + 6;
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        if (message != null && parent.millis() < messageUntil)
        {
            parent.fill(WARNING);
            parent.text(fit(message, viewWidth), viewX, y);
            return;
        }
        parent.fill(parent.getUiConfig().getFontColor(), 160);
        float  mouseX = parent.mouseX;
        float  mouseY = parent.mouseY;
        String where;
        if (inView(mouseX, mouseY))
        {
            float x  = sceneX(mouseX);
            float y2 = sceneY(mouseY);
            String what = litArea.zones().contains(x, y2) ? "dark zone"
                : litArea.contains(x, y2) ? "lit" : "not covered by a mapped output";
            where = String.format("x %.3f   y %.3f   %s   ", x, y2, what);
        }
        else
        {
            where = "";
        }
        parent.text(fit(where + String.format("zoom %.1fx   ", zoom)
                + "Drag empty space to pan, wheel to zoom. Shift+wheel scales the selection, Ctrl+wheel turns it.",
            viewWidth), viewX, y);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The scene

    private void drawScene()
    {
        parent.clip(viewX, viewY, viewWidth, viewHeight);
        parent.noStroke();
        parent.fill(8);
        parent.rect(viewX, viewY, viewWidth, viewHeight);

        float left   = screenX(-1);
        float top    = screenY(1);
        float width  = screenX(1) - left;
        float height = screenY(-1) - top;
        parent.fill(20);
        parent.stroke(70);
        parent.strokeWeight(1);
        parent.rect(left, top, width, height);
        drawBackground(left, top, width, height);
        if (showGrid)
        {
            drawGrid();
        }

        List<ProjectionMapper.Mapped> mapped = mapper.getMappedOutputs();
        for (ProjectionMapper.Mapped each : mapped)
        {
            drawOutput(each.id(), each.placement(), each.toScene(), true);
        }
        if (selected == Kind.OUTPUT && mapper.getMapped(selectedOutput) == null)
        {
            // Not mapped yet: shown while it's selected, so it can be put in place first
            OutputPlacement placement = mapper.getPlacement(selectedOutput);
            drawOutput(selectedOutput, placement, Homography.fromFrame(placement.getFlatCorners()), false);
        }
        drawZones();
        drawPaths();
        if (showPreview)
        {
            drawPreview();
        }
        if (showLive)
        {
            drawLive(mapped);
        }
        drawDrawing();
        drawSelectionHandles();
        parent.noClip();

        parent.noFill();
        parent.stroke(parent.getUiConfig().getForegroundColor());
        parent.strokeWeight(1);
        parent.rect(viewX, viewY, viewWidth, viewHeight);
    }

    private void drawBackground(float left, float top, float width, float height)
    {
        String path = settings().getBackgroundImage();
        if (!Objects.equals(path, backgroundPath))
        {
            backgroundPath = path;
            background = null;
            if (path != null)
            {
                if (new File(path).isFile())
                {
                    background = parent.loadImage(path);
                }
                if (background == null)
                {
                    flash("Could not load the photo " + path);
                }
            }
        }
        if (background != null && background.width > 0)
        {
            parent.tint(255, 255 * settings().getBackgroundOpacity());
            parent.image(background, left, top, width, height);
            parent.noTint();
        }
    }

    private void drawGrid()
    {
        parent.strokeWeight(1);
        for (int k = 1; k < 8; k++)
        {
            float at = -1 + k * 0.25f;
            parent.stroke(255, k == 4 ? 45 : 18);
            parent.line(screenX(at), screenY(1), screenX(at), screenY(-1));
            parent.line(screenX(-1), screenY(at), screenX(1), screenY(at));
        }
    }

    private void drawOutput(String id, OutputPlacement placement, Homography toScene, boolean mapped)
    {
        int     colour = argb(mapper.getColour(id));
        float[] xy     = placement.getFlatCorners();
        if (showCoverage && mapped)
        {
            parent.noStroke();
            parent.fill(colour, 34);
            parent.beginShape();
            for (int i = 0; i < 4; i++)
            {
                parent.vertex(screenX(xy[2 * i]), screenY(xy[2 * i + 1]));
            }
            parent.endShape(PConstants.CLOSE);
        }
        // The frame's grid, to see the perspective
        if (toScene != null)
        {
            parent.stroke(colour, mapped ? 60 : 40);
            parent.strokeWeight(1);
            float[] a = new float[2];
            float[] b = new float[2];
            for (float at : new float[]{-0.5f, 0, 0.5f})
            {
                if (toScene.apply(at, -1, a) && toScene.apply(at, 1, b))
                {
                    parent.line(screenX(a[0]), screenY(a[1]), screenX(b[0]), screenY(b[1]));
                }
                if (toScene.apply(-1, at, a) && toScene.apply(1, at, b))
                {
                    parent.line(screenX(a[0]), screenY(a[1]), screenX(b[0]), screenY(b[1]));
                }
            }
        }
        boolean isSelected = selected == Kind.OUTPUT && id.equals(selectedOutput);
        parent.noFill();
        parent.stroke(colour, mapped ? 255 : 140);
        parent.strokeWeight(isSelected ? 3 : mapped ? 2 : 1);
        parent.beginShape();
        for (int i = 0; i < 4; i++)
        {
            parent.vertex(screenX(xy[2 * i]), screenY(xy[2 * i + 1]));
        }
        parent.endShape(PConstants.CLOSE);
        // The top edge is thicker, to see which way is up
        parent.strokeWeight(isSelected ? 6 : 4);
        parent.line(screenX(xy[0]), screenY(xy[1]), screenX(xy[2]), screenY(xy[3]));

        float[]    middle = new float[2];
        ScenePoint centre = placement.getCentroid();
        if (toScene == null || !toScene.apply(0, 0, middle))
        {
            middle[0] = centre.getX();
            middle[1] = centre.getY();
        }
        parent.fill(colour, mapped ? 255 : 160);
        parent.textFont(parent.getFont(18));
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        int         number  = mapper.getNumber(id);
        String      label   = (number > 0 ? "#" + number + "  " : "") + outputManager.getLabel(id);
        TestPattern pattern = mapper.getTestPattern(id);
        parent.text(label + (mapped ? "" : "\n(not mapped)") + (pattern == null ? "" : "\nTest: " + pattern.getLabel()),
            screenX(middle[0]), screenY(middle[1]));
    }

    private void drawZones()
    {
        List<DarkZone> zones = settings().getDarkZones();
        for (int i = 0; i < zones.size(); i++)
        {
            DarkZone         zone   = zones.get(i);
            List<ScenePoint> points = zone.getPoints();
            if (points.size() < 2)
            {
                continue;
            }
            boolean isSelected = selected == Kind.ZONE && i == selectedIndex;
            parent.fill(ZONE_COLOUR, zone.isEnabled() ? 80 : 25);
            parent.stroke(ZONE_COLOUR, zone.isEnabled() ? 255 : 110);
            parent.strokeWeight(isSelected ? 3 : 2);
            parent.beginShape();
            for (ScenePoint point : points)
            {
                parent.vertex(screenX(point.getX()), screenY(point.getY()));
            }
            parent.endShape(PConstants.CLOSE);
            float cx = 0, cy = 0;
            for (ScenePoint point : points)
            {
                cx += point.getX() / points.size();
                cy += point.getY() / points.size();
            }
            parent.fill(255, zone.isEnabled() ? 220 : 110);
            parent.textFont(parent.getFont(14));
            parent.textAlign(PConstants.CENTER, PConstants.CENTER);
            parent.text(zone.getName() + (zone.isEnabled() ? "" : " (off)"), screenX(cx), screenY(cy));
        }
    }

    private void drawPaths()
    {
        List<AnimationPath> paths = settings().getPaths();
        for (int i = 0; i < paths.size(); i++)
        {
            AnimationPath    path   = paths.get(i);
            List<ScenePoint> points = path.getPoints();
            if (points.size() < 2)
            {
                continue;
            }
            boolean isSelected = selected == Kind.PATH && i == selectedIndex;
            int     colour     = argb(path.getColour());
            int     edges      = path.isClosed() && points.size() >= 3 ? points.size() : points.size() - 1;
            parent.strokeWeight(isSelected ? 3 : 2);
            for (int e = 0; e < edges; e++)
            {
                ScenePoint a = points.get(e);
                ScenePoint b = points.get((e + 1) % points.size());
                // In pieces, so the parts that aren't lit (any more: zones and outputs can have moved) show in red
                int pieces = 16;
                for (int p = 0; p < pieces; p++)
                {
                    float   t0  = (float) p / pieces;
                    float   t1  = (float) (p + 1) / pieces;
                    float   x0  = a.getX() + (b.getX() - a.getX()) * t0;
                    float   y0  = a.getY() + (b.getY() - a.getY()) * t0;
                    float   x1  = a.getX() + (b.getX() - a.getX()) * t1;
                    float   y1  = a.getY() + (b.getY() - a.getY()) * t1;
                    boolean lit = litArea.contains((x0 + x1) / 2, (y0 + y1) / 2);
                    parent.stroke(lit ? colour : RED, path.isEnabled() ? (lit ? 150 : 255) : 70);
                    parent.line(screenX(x0), screenY(y0), screenX(x1), screenY(y1));
                }
            }
            // Where it starts, and which way it goes
            ScenePoint start = points.getFirst();
            ScenePoint next  = points.get(1);
            parent.noStroke();
            parent.fill(colour, path.isEnabled() ? 220 : 80);
            parent.circle(screenX(start.getX()), screenY(start.getY()), 10);
            drawArrow(screenX(start.getX()), screenY(start.getY()), screenX(next.getX()), screenY(next.getY()),
                colour);
        }
    }

    private void drawArrow(float ax, float ay, float bx, float by, int colour)
    {
        float mx    = (ax + bx) / 2;
        float my    = (ay + by) / 2;
        float angle = PApplet.atan2(by - ay, bx - ax);
        float size  = 9;
        parent.fill(colour);
        parent.noStroke();
        parent.triangle(mx + PApplet.cos(angle) * size, my + PApplet.sin(angle) * size,
            mx + PApplet.cos(angle + 2.5f) * size, my + PApplet.sin(angle + 2.5f) * size,
            mx + PApplet.cos(angle - 2.5f) * size, my + PApplet.sin(angle - 2.5f) * size);
    }

    /**
     * The paths as they're animated right now, on screen only.
     */
    private void drawPreview()
    {
        List<IldaPoint>     points = new ArrayList<>();
        double              beats  = parent.getBeatClock().getPosition();
        List<AnimationPath> paths  = settings().getPaths();
        for (int i = 0; i < paths.size(); i++)
        {
            AnimationPath path = paths.get(i);
            if (path.isEnabled() || (selected == Kind.PATH && i == selectedIndex))
            {
                PathRenderer.render(path, beats, settings().getSceneAspect(), points);
            }
        }
        drawFrame(points, null, 4, 255);
    }

    /**
     * What every mapped output draws right now, brought back into the scene: blending, dark zones and test patterns
     * included. When no output is mapped, what's sent to the scene.
     */
    private void drawLive(List<ProjectionMapper.Mapped> mapped)
    {
        if (mapped.isEmpty())
        {
            drawFrame(mapper.getLastScene(), null, 1, 160);
            return;
        }
        for (ProjectionMapper.Mapped each : mapped)
        {
            LaserOutputWrapper output = outputManager.getOutput(each.id());
            List<IldaPoint>    points = output == null ? null : output.getLastPoints();
            if (points != null)
            {
                drawFrame(points, each.toScene(), 2, 235);
            }
        }
    }

    /**
     * Draws the lit lines of a frame in their colours, mapped to the scene first when there's a homography.
     */
    private void drawFrame(List<IldaPoint> points, Homography toScene, float weight, int alpha)
    {
        parent.strokeWeight(weight);
        float[] mapped   = new float[2];
        boolean previous = false;
        float   px       = 0;
        float   py       = 0;
        for (IldaPoint point : points)
        {
            float x = point.getX();
            float y = point.getY();
            if (toScene != null)
            {
                if (!toScene.apply(x, y, mapped))
                {
                    previous = false;
                    continue;
                }
                x = mapped[0];
                y = mapped[1];
            }
            float sx     = screenX(x);
            float sy     = screenY(y);
            int   colour = point.getColour() & 0xFFFFFF;
            if (previous && !point.isBlanked() && colour != 0)
            {
                parent.stroke(argb(colour), alpha);
                parent.line(px, py, sx, sy);
            }
            previous = true;
            px = sx;
            py = sy;
        }
    }

    /**
     * The zone or path being drawn, with a line to the mouse.
     */
    private void drawDrawing()
    {
        if (tool == Tool.SELECT)
        {
            return;
        }
        int   colour = tool == Tool.DRAW_ZONE ? ZONE_COLOUR : GREEN;
        float mouseX = parent.mouseX;
        float mouseY = parent.mouseY;
        parent.stroke(colour);
        parent.strokeWeight(2);
        for (int i = 1; i < drawing.size(); i++)
        {
            parent.line(screenX(drawing.get(i - 1).getX()), screenY(drawing.get(i - 1).getY()),
                screenX(drawing.get(i).getX()), screenY(drawing.get(i).getY()));
        }
        if (!drawing.isEmpty() && inView(mouseX, mouseY))
        {
            parent.stroke(colour, 120);
            parent.line(screenX(drawing.getLast().getX()), screenY(drawing.getLast().getY()), mouseX, mouseY);
        }
        parent.noStroke();
        for (int i = 0; i < drawing.size(); i++)
        {
            parent.fill(i == 0 && drawing.size() >= 3 ? 255 : colour);
            parent.circle(screenX(drawing.get(i).getX()), screenY(drawing.get(i).getY()), i == 0 ? 12 : 8);
        }
        if (tool == Tool.DRAW_PATH && inView(mouseX, mouseY))
        {
            // Whether a point can go here
            boolean lit = litArea.contains(sceneX(mouseX), sceneY(mouseY));
            parent.noFill();
            parent.stroke(lit ? GREEN : RED);
            parent.strokeWeight(2);
            parent.circle(mouseX, mouseY, 18);
        }
    }

    private void drawSelectionHandles()
    {
        List<ScenePoint> handles;
        int              colour;
        boolean          square = selected == Kind.OUTPUT;
        if (square)
        {
            handles = mapper.getPlacement(selectedOutput).getCorners();
            colour = argb(mapper.getColour(selectedOutput));
        }
        else
        {
            handles = selectedPoints();
            AnimationPath path = selectedPath();
            if (handles == null)
            {
                return;
            }
            colour = path == null ? ZONE_COLOUR : argb(path.getColour());
        }
        float mouseX  = parent.mouseX;
        float mouseY  = parent.mouseY;
        int   hovered = drag == Drag.NONE && tool == Tool.SELECT ? handleAt(handles, mouseX, mouseY) : -1;
        parent.rectMode(PConstants.CENTER);
        parent.strokeWeight(2);
        parent.stroke(255);
        for (int i = 0; i < handles.size(); i++)
        {
            boolean active = i == activeHandle || i == hovered;
            float   size   = active ? HANDLE_SIZE + 4 : HANDLE_SIZE;
            parent.fill(active ? parent.getUiConfig().getActiveColor() : colour);
            float x = screenX(handles.get(i).getX());
            float y = screenY(handles.get(i).getY());
            if (square)
            {
                parent.rect(x, y, size, size);
            }
            else
            {
                parent.circle(x, y, size);
            }
        }
        parent.rectMode(PConstants.CORNER);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The column on the left

    private void drawLeft(boolean clicked, List<Runnable> actions)
    {
        float height = Math.max(ROW_HEIGHT, parent.height - TOP - BOTTOM_MARGIN);
        scrollbar.setViewport(LEFT_X, TOP, LEFT_WIDTH, height).setContentLength(contentHeight);
        scrollbar.update();
        float   width  = scrollbar.getContentWidth() - (scrollbar.isNeeded() ? 8 : 0);
        boolean active = clicked && scrollbar.isOver(parent.mouseX, parent.mouseY) && !scrollbar.isDragging();

        parent.clip(LEFT_X, TOP, LEFT_WIDTH, height);
        float top = TOP - scrollbar.getOffset();
        float y   = top;
        y = drawOutputs(LEFT_X, y, width, active, actions) + SECTION_GAP;
        y = drawSceneSettings(LEFT_X, y, width, active, actions) + SECTION_GAP;
        y = drawZoneList(LEFT_X, y, width, active, actions) + SECTION_GAP;
        y = drawPathList(LEFT_X, y, width, active, actions);
        contentHeight = y - top;
        parent.noClip();
        scrollbar.display(parent.g);
    }

    private float title(String text, float x, float y)
    {
        parent.fill(parent.getUiConfig().getFontColor());
        parent.textFont(parent.getFont(26));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text(text, x, y);
        return y + 38;
    }

    /**
     * Small, dimmed text, wrapped in the width.
     *
     * @return y below it
     */
    private float hint(String text, float x, float y, float width)
    {
        parent.fill(parent.getUiConfig().getFontColor(), 150);
        parent.textFont(parent.getFont(15));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        // Word wrapping leaves some room at the end of lines: estimate on the safe side
        float lines  = Math.max(1, (float) Math.ceil(parent.textWidth(text) * 1.12f / Math.max(1, width - 10)));
        float height = lines * 19;
        parent.text(text, x, y, width, height + 4);
        return y + height + 4;
    }

    private float drawOutputs(float x, float y, float width, boolean clicked, List<Runnable> actions)
    {
        y = title("Outputs", x, y);
        List<String> ids = outputManager.getMappableIds();
        if (ids.isEmpty())
        {
            y = hint("No lasers yet. Etherdreams show up here as soon as they're found on the network.", x, y,
                width);
        }
        for (String id : ids)
        {
            y = drawOutputRow(id, x, y, width, clicked, actions);
            if (selected == Kind.OUTPUT && id.equals(selectedOutput))
            {
                y = drawOutputDetails(id, x + INDENT, y, width - INDENT, clicked, actions);
            }
        }
        return y;
    }

    private float drawOutputRow(String id, float x, float y, float width, boolean clicked, List<Runnable> actions)
    {
        UIConfig        config     = parent.getUiConfig();
        boolean         configured = outputManager.isConfigured(id);
        boolean         isSelected = selected == Kind.OUTPUT && id.equals(selectedOutput);
        OutputPlacement placement  = mapper.getSettings().getPlacements().get(id);
        boolean         mapped     = configured && placement != null && placement.isMapped();
        TestPattern     pattern    = mapper.getTestPattern(id);
        float           h          = ROW_HEIGHT;

        rowBox(x, y, width, h, isSelected);
        parent.noStroke();
        parent.fill(configured ? argb(mapper.getColour(id)) : parent.color(90));
        parent.rect(x, y, 7, h, 3, 0, 0, 3);

        float   testX  = x + width - 6 - 76;
        float   mapX   = testX - GAP - 96;
        boolean mapHit = button(mapped ? "Mapped" : "Map", mapX, y + 6, 96, h - 12, clicked, mapped, true);
        boolean testHit = button(pattern != null ? "Test on" : "Test", testX, y + 6, 76, h - 12, clicked,
            pattern != null, true);

        parent.fill(outputManager.isConnected(id) ? GREEN : RED);
        parent.noStroke();
        parent.circle(mapX - 14, y + h / 2, 10);
        parent.fill(config.getFontColor());
        parent.textFont(parent.getFont(17));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        String label = (configured ? "#" + mapper.getNumber(id) + "  " : "") + outputManager.getLabel(id);
        parent.text(fit(label, mapX - x - 46), x + 16, y + h / 2);

        if (mapHit)
        {
            actions.add(() ->
            {
                select(Kind.OUTPUT, id, -1);
                toggleMapped(id);
            });
        }
        else if (testHit)
        {
            actions.add(() ->
            {
                select(Kind.OUTPUT, id, -1);
                setTest(id, pattern == null ? lastPatterns.getOrDefault(id, TestPattern.GRID) : null);
            });
        }
        else if (clicked && isOver(x, y, width, h))
        {
            actions.add(() -> select(isSelected ? Kind.NONE : Kind.OUTPUT, isSelected ? null : id, -1));
        }
        return y + h + GAP;
    }

    private void toggleMapped(String id)
    {
        if (!outputManager.ensureConfigured(id))
        {
            return;
        }
        edit(() ->
        {
            OutputPlacement placement = mapper.getPlacement(id);
            placement.setMapped(!placement.isMapped());
        });
    }

    private void setTest(String id, TestPattern pattern)
    {
        boolean wasConfigured = outputManager.isConfigured(id);
        if (pattern != null)
        {
            lastPatterns.put(id, pattern);
        }
        mapper.setTestPattern(id, pattern);
        if (!wasConfigured && outputManager.isConfigured(id))
        {
            parent.markSettingsChanged();
        }
    }

    private float drawOutputDetails(String id, float x, float y, float width, boolean clicked,
        List<Runnable> actions)
    {
        boolean     mapped  = mapper.getMapped(id) != null;
        TestPattern current = mapper.getTestPattern(id);
        parent.fill(parent.getUiConfig().getFontColor(), 200);
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text("Test pattern", x, y + 2);
        y += 24;
        TestPattern[] patterns = TestPattern.values();
        float         w        = (width - 2 * GAP) / 3;
        TestPattern   hovered  = null;
        for (int i = 0; i < patterns.length; i++)
        {
            TestPattern pattern = patterns[i];
            float       bx      = x + (i % 3) * (w + GAP);
            float       by      = y + (i / 3) * (SMALL_HEIGHT + GAP);
            boolean     enabled = !pattern.needsMapping() || mapped;
            if (isOver(bx, by, w, SMALL_HEIGHT))
            {
                hovered = pattern;
            }
            if (button(pattern.getLabel(), bx, by, w, SMALL_HEIGHT, clicked, pattern == current, enabled))
            {
                actions.add(() ->
                {
                    if (!enabled)
                    {
                        flash("Map the output first: the " + pattern.getLabel()
                            + " pattern needs to know where it is in the scene.");
                    }
                    else
                    {
                        setTest(id, pattern == current ? null : pattern);
                    }
                });
            }
        }
        y += 2 * (SMALL_HEIGHT + GAP);
        TestPattern described = hovered != null ? hovered : current;
        y = hint(described == null ? "Click a pattern to show it on this laser instead of its content."
                : described.getDescription() + (described.needsMapping() && !mapped ? " (needs the output mapped)" :
                ""),
            x, y, width) + 4;

        float           third     = (width - 2 * GAP) / 3;
        OutputPlacement placement = mapper.getPlacement(id);
        if (button("Fill scene", x, y, third, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(() -> edit(() -> placement.setCorners(OutputPlacement.sceneCorners())));
        }
        if (button("Reset", x + third + GAP, y, third, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(() -> edit(() -> placement.setCorners(OutputPlacement.defaultCorners(
                Math.max(0, mapper.getNumber(id) - 1)))));
        }
        if (button("Centre view", x + 2 * (third + GAP), y, third, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(() ->
            {
                ScenePoint centre = placement.getCentroid();
                panX = centre.getX();
                panY = centre.getY();
            });
        }
        y += SMALL_HEIGHT + GAP;
        y = hint("Drag its corners so the pattern lands where it should; the thick edge is the top. Arrow keys "
            + "nudge the corner you touched last (Shift: 10x), or all of it when none is.", x, y, width);
        return y + GAP;
    }

    private float drawSceneSettings(float x, float y, float width, boolean clicked, List<Runnable> actions)
    {
        y = title("Scene", x, y);
        MappingSettings settings = settings();

        // The scene must be in a slot to get anything from the matrix
        int slots = parent.getLaserMatrix().getOutputs();
        if (outputManager.isSceneInSlot(slots))
        {
            y = hint("The scene is in matrix output " + (outputManager.getSlotOf(OutputManager.SCENE_ID) + 1)
                + ": what's patched there is mapped onto the lasers.", x, y, width);
        }
        else
        {
            parent.fill(WARNING);
            parent.textFont(parent.getFont(15));
            parent.textAlign(PConstants.LEFT, PConstants.TOP);
            parent.text("The scene isn't in a matrix output slot: nothing from the matrix reaches the mapped "
                + "outputs yet.", x, y, width, 44);
            y += 46;
            if (button("Put the scene in a free slot", x, y, width, SMALL_HEIGHT, clicked, false, true))
            {
                actions.add(this::putSceneInSlot);
            }
            y += SMALL_HEIGHT + GAP;
        }
        y += 4;

        y = label("Overlap", x, y);
        BlendMode[] modes = BlendMode.values();
        float       w     = (width - 2 * GAP) / modes.length;
        for (int i = 0; i < modes.length; i++)
        {
            BlendMode mode = modes[i];
            if (button(mode.getLabel(), x + i * (w + GAP), y, w, SMALL_HEIGHT, clicked,
                settings.getBlendMode() == mode, true))
            {
                actions.add(() -> edit(() -> settings.setBlendMode(mode)));
            }
        }
        y += SMALL_HEIGHT + GAP;
        y = hint(blendDescription(settings.getBlendMode()), x, y, width);
        if (settings.getBlendMode() == BlendMode.FEATHER)
        {
            int step = stepper("Feather width", Math.round(settings.getBlendWidth() * 100) + " %", x, y, width,
                clicked);
            if (step != 0)
            {
                actions.add(() -> edit(() -> settings.setBlendWidth(Math.round(
                    (settings.getBlendWidth() + step * 0.05f) * 20) / 20f)));
            }
            y += SMALL_HEIGHT + GAP;
        }

        y = label("Aspect ratio", x, y + 4);
        float aw = (width - (ASPECTS.length - 1) * GAP) / ASPECTS.length;
        for (int i = 0; i < ASPECTS.length; i++)
        {
            float  aspect = ASPECTS[i][0] / ASPECTS[i][1];
            String text   = (int) ASPECTS[i][0] + ":" + (int) ASPECTS[i][1];
            if (button(text, x + i * (aw + GAP), y, aw, SMALL_HEIGHT, clicked,
                Math.abs(settings.getSceneAspect() - aspect) < 0.01f, true))
            {
                actions.add(() -> edit(() -> settings.setSceneAspect(aspect)));
            }
        }
        y += SMALL_HEIGHT + GAP;

        y = label("Photo of the venue", x, y + 4);
        float half = (width - GAP) / 2;
        if (button("Choose...", x, y, half, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(this::chooseBackground);
        }
        if (button("Remove", x + half + GAP, y, half, SMALL_HEIGHT, clicked, false,
            settings.getBackgroundImage() != null))
        {
            actions.add(() -> edit(() -> settings.setBackgroundImage(null)));
        }
        y += SMALL_HEIGHT + GAP;
        if (settings.getBackgroundImage() != null)
        {
            int step = stepper("Photo opacity", Math.round(settings.getBackgroundOpacity() * 100) + " %", x, y,
                width, clicked);
            if (step != 0)
            {
                actions.add(() -> continuousEdit(() -> settings.setBackgroundOpacity(Math.round(
                    (settings.getBackgroundOpacity() + step * 0.1f) * 10) / 10f)));
            }
            y += SMALL_HEIGHT + GAP;
        }
        return y;
    }

    private float label(String text, float x, float y)
    {
        parent.fill(parent.getUiConfig().getFontColor(), 200);
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.TOP);
        parent.text(text, x, y);
        return y + 24;
    }

    private void putSceneInSlot()
    {
        int slots = parent.getLaserMatrix().getOutputs();
        for (int slot = 0; slot < slots; slot++)
        {
            if (outputManager.getSlot(slot) == null)
            {
                int free = slot;
                parent.doAction(new ChangeOutputSlotsAction(outputManager,
                    () -> outputManager.assign(OutputManager.SCENE_ID, free)));
                flash("The scene is in matrix output " + (free + 1) + " now. Patch sources to it on the Play tab.");
                return;
            }
        }
        flash("No free matrix output: free one on the Outputs tab, or add an output column in Settings.");
    }

    private void chooseBackground()
    {
        String current = settings().getBackgroundImage();
        File   initial = current == null ? new File(parent.sketchPath()) : new File(current);
        FileChooser.openAny("Choose a photo of the venue", "Images", new String[]{"png", "jpg", "jpeg", "gif", "tga"},
            initial, file -> parent.runOnDrawThread(
                () -> edit(() -> settings().setBackgroundImage(file.getAbsolutePath()))));
    }

    private float drawZoneList(float x, float y, float width, boolean clicked, List<Runnable> actions)
    {
        float titleY = y;
        y = title("Dark zones", x, y);
        float bw = 90;
        if (button("+ Draw", x + width - 2 * bw - GAP, titleY, bw, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(() -> startDrawing(Tool.DRAW_ZONE));
        }
        if (button("+ Box", x + width - bw, titleY, bw, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(this::addBoxZone);
        }
        List<DarkZone> zones = settings().getDarkZones();
        if (zones.isEmpty())
        {
            y = hint("None yet. Mapped outputs never light up a dark zone, whatever they're sent: windows, doors, "
                + "the audience.", x, y, width);
        }
        for (int i = 0; i < zones.size(); i++)
        {
            DarkZone zone       = zones.get(i);
            int      index      = i;
            boolean  isSelected = selected == Kind.ZONE && i == selectedIndex;
            float    h          = SMALL_HEIGHT + 8;
            rowBox(x, y, width, h, isSelected);
            parent.noStroke();
            parent.fill(ZONE_COLOUR);
            parent.rect(x, y, 7, h, 3, 0, 0, 3);
            float deleteX = x + width - 6 - 80;
            float onX     = deleteX - GAP - 60;
            boolean onHit = button(zone.isEnabled() ? "On" : "Off", onX, y + 4, 60, h - 8, clicked,
                zone.isEnabled(), true);
            boolean deleteHit = button("Delete", deleteX, y + 4, 80, h - 8, clicked, false, true);
            parent.fill(parent.getUiConfig().getFontColor(), zone.isEnabled() ? 255 : 130);
            parent.textFont(parent.getFont(17));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            parent.text(fit(zone.getName() + "  (" + zone.getPoints().size() + " corners)", onX - x - 24),
                x + 16, y + h / 2);
            if (onHit)
            {
                actions.add(() -> edit(() -> zone.setEnabled(!zone.isEnabled())));
            }
            else if (deleteHit)
            {
                actions.add(() ->
                {
                    edit(() -> settings().getDarkZones().remove(zone));
                    select(Kind.NONE, null, -1);
                });
            }
            else if (clicked && isOver(x, y, width, h))
            {
                actions.add(() -> select(isSelected ? Kind.NONE : Kind.ZONE, null, isSelected ? -1 : index));
            }
            y += h + GAP;
            if (isSelected)
            {
                y = hint("Drag its corners, or all of it. Right-click a corner to remove it, an edge to add one. "
                    + "Delete removes the corner you touched last, or the zone.", x + INDENT, y, width - INDENT)
                    + GAP;
            }
        }
        return y;
    }

    private float drawPathList(float x, float y, float width, boolean clicked, List<Runnable> actions)
    {
        float titleY = y;
        y = title("Animation paths", x, y);
        float bw = 90;
        if (button("+ Draw", x + width - bw, titleY, bw, SMALL_HEIGHT, clicked, false, true))
        {
            actions.add(() -> startDrawing(Tool.DRAW_PATH));
        }
        List<AnimationPath> paths = settings().getPaths();
        if (paths.isEmpty())
        {
            y = hint("None yet. Paths are routes through the lit part of the scene that comets, dashes and lines "
                + "follow in time with the beat.", x, y, width);
        }
        for (int i = 0; i < paths.size(); i++)
        {
            AnimationPath path       = paths.get(i);
            int           index      = i;
            boolean       isSelected = selected == Kind.PATH && i == selectedIndex;
            float         h          = SMALL_HEIGHT + 8;
            rowBox(x, y, width, h, isSelected);
            parent.noStroke();
            parent.fill(argb(path.getColour()));
            parent.rect(x, y, 7, h, 3, 0, 0, 3);
            float deleteX = x + width - 6 - 80;
            float onX     = deleteX - GAP - 60;
            boolean onHit = button(path.isEnabled() ? "On" : "Off", onX, y + 4, 60, h - 8, clicked,
                path.isEnabled(), true);
            boolean deleteHit = button("Delete", deleteX, y + 4, 80, h - 8, clicked, false, true);
            parent.fill(parent.getUiConfig().getFontColor(), path.isEnabled() ? 255 : 130);
            parent.textFont(parent.getFont(17));
            parent.textAlign(PConstants.LEFT, PConstants.CENTER);
            parent.text(fit(path.getName() + "  " + path.getMode().getLabel() + ", " + path.getBeatsPerLoop()
                + " beats", onX - x - 24), x + 16, y + h / 2);
            if (onHit)
            {
                actions.add(() -> edit(() -> path.setEnabled(!path.isEnabled())));
            }
            else if (deleteHit)
            {
                actions.add(() ->
                {
                    edit(() -> settings().getPaths().remove(path));
                    select(Kind.NONE, null, -1);
                });
            }
            else if (clicked && isOver(x, y, width, h))
            {
                actions.add(() -> select(isSelected ? Kind.NONE : Kind.PATH, null, isSelected ? -1 : index));
            }
            y += h + GAP;
            if (isSelected)
            {
                y = drawPathDetails(path, x + INDENT, y, width - INDENT, clicked, actions);
            }
        }
        if (!paths.isEmpty())
        {
            y = hint("To send paths to the lasers, choose the Scene paths source for a matrix row and patch the row "
                + "to the scene's output.", x, y + 4, width);
        }
        return y;
    }

    private float drawPathDetails(AnimationPath path, float x, float y, float width, boolean clicked,
        List<Runnable> actions)
    {
        AnimationPath.Mode[] modes = AnimationPath.Mode.values();
        float                w     = (width - (modes.length - 1) * GAP) / modes.length;
        for (int i = 0; i < modes.length; i++)
        {
            AnimationPath.Mode mode = modes[i];
            if (button(mode.getLabel(), x + i * (w + GAP), y, w, SMALL_HEIGHT, clicked, path.getMode() == mode, true))
            {
                actions.add(() -> edit(() -> path.setMode(mode)));
            }
        }
        y += SMALL_HEIGHT + GAP;

        int beats = stepper("Beats per loop", Integer.toString(path.getBeatsPerLoop()), x, y, width, clicked);
        if (beats != 0)
        {
            actions.add(() -> edit(() -> path.setBeatsPerLoop(nextBeatStep(path.getBeatsPerLoop(), beats))));
        }
        y += SMALL_HEIGHT + GAP;
        boolean moving = path.getMode() == AnimationPath.Mode.COMET || path.getMode() == AnimationPath.Mode.DASHES;
        if (moving)
        {
            String what = path.getMode() == AnimationPath.Mode.COMET ? "Tail length" : "Dash length";
            int    tail = stepper(what, Math.round(path.getTail() * 100) + " %", x, y, width, clicked);
            if (tail != 0)
            {
                actions.add(() -> edit(() -> path.setTail(Math.round((path.getTail() + tail * 0.05f) * 20) / 20f)));
            }
            y += SMALL_HEIGHT + GAP;
            int runners = stepper(path.getMode() == AnimationPath.Mode.COMET ? "Comets" : "Dashes",
                Integer.toString(path.getRunners()), x, y, width, clicked);
            if (runners != 0)
            {
                actions.add(() -> edit(() -> path.setRunners(path.getRunners() + runners)));
            }
            y += SMALL_HEIGHT + GAP;
        }

        float third = (width - 2 * GAP) / 3;
        if (button("Closed", x, y, third, SMALL_HEIGHT, clicked, path.isClosed(), path.getPoints().size() >= 3))
        {
            actions.add(() -> edit(() -> path.setClosed(!path.isClosed() && path.getPoints().size() >= 3)));
        }
        if (button("Ping-pong", x + third + GAP, y, third, SMALL_HEIGHT, clicked, path.isPingPong(), true))
        {
            actions.add(() -> edit(() -> path.setPingPong(!path.isPingPong())));
        }
        if (button("Reverse", x + 2 * (third + GAP), y, third, SMALL_HEIGHT, clicked, path.isReverse(), true))
        {
            actions.add(() -> edit(() -> path.setReverse(!path.isReverse())));
        }
        y += SMALL_HEIGHT + GAP;

        float size = Math.min(SMALL_HEIGHT, (width - (PATH_COLOURS.length - 1) * GAP) / PATH_COLOURS.length);
        for (int i = 0; i < PATH_COLOURS.length; i++)
        {
            int     colour = PATH_COLOURS[i];
            float   sx     = x + i * (size + GAP);
            boolean chosen = path.getColour() == colour;
            parent.stroke(chosen ? 255 : 80);
            parent.strokeWeight(chosen ? 3 : 1);
            parent.fill(argb(colour));
            parent.rect(sx, y, size, size, 3);
            if (clicked && isOver(sx, y, size, size))
            {
                actions.add(() -> edit(() -> path.setColour(colour)));
            }
        }
        parent.strokeWeight(1);
        y += size + GAP;
        y = hint(String.format("%d points, %.2f long. Drag them in the scene; they stay in the lit part. Right-click "
                + "a point to remove it, an edge to add one.", path.getPoints().size(),
            PathRenderer.length(path, settings().getSceneAspect())), x, y, width);
        return y + GAP;
    }

    /**
     * A label, its value and - and + buttons on one row.
     *
     * @return -1 or 1 when - or + was clicked, 0 otherwise
     */
    private int stepper(String label, String value, float x, float y, float width, boolean clicked)
    {
        parent.fill(parent.getUiConfig().getFontColor(), 200);
        parent.textFont(parent.getFont(16));
        parent.textAlign(PConstants.LEFT, PConstants.CENTER);
        parent.text(label, x, y + SMALL_HEIGHT / 2f);
        float   buttonWidth = 40;
        float   plusX       = x + width - buttonWidth;
        float   valueX      = plusX - GAP - 80;
        float   minusX      = valueX - GAP - buttonWidth;
        boolean minus       = button("-", minusX, y, buttonWidth, SMALL_HEIGHT, clicked, false, true);
        boolean plus        = button("+", plusX, y, buttonWidth, SMALL_HEIGHT, clicked, false, true);
        parent.fill(parent.getUiConfig().getFontColor());
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        parent.text(value, valueX + 40, y + SMALL_HEIGHT / 2f);
        return minus ? -1 : plus ? 1 : 0;
    }

    private void rowBox(float x, float y, float width, float height, boolean highlighted)
    {
        UIConfig config = parent.getUiConfig();
        parent.strokeWeight(highlighted ? 3 : 1);
        parent.stroke(highlighted ? config.getActiveColor() : config.getForegroundColor());
        parent.fill(config.getIdleColor());
        parent.rect(x, y, width, height, 3);
        parent.strokeWeight(1);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Drawing helpers

    /**
     * Draws a button.
     *
     * @return whether it was clicked (also when it's disabled, so it can say why it is)
     */
    private boolean button(String label, float x, float y, float width, float height, boolean clicked,
        boolean highlighted, boolean enabled)
    {
        UIConfig config = parent.getUiConfig();
        boolean  over   = isOver(x, y, width, height);
        parent.strokeWeight(highlighted ? 3 : 1);
        parent.stroke(over && enabled ? config.getMouseOverColor()
            : highlighted ? config.getActiveColor() : config.getForegroundColor());
        parent.fill(highlighted ? config.getForegroundColor() : config.getIdleColor());
        parent.rect(x, y, width, height, 3);
        parent.strokeWeight(1);
        parent.fill(config.getFontColor(), enabled ? 255 : 90);
        parent.textFont(parent.getFont(height < 36 ? 15 : 17));
        parent.textAlign(PConstants.CENTER, PConstants.CENTER);
        parent.text(fit(label, width - 8), x + width / 2, y + height / 2 - 1);
        return over && clicked;
    }

    private boolean isOver(float x, float y, float width, float height)
    {
        return parent.mouseX >= x && parent.mouseX < x + width && parent.mouseY >= y && parent.mouseY < y + height;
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

    private enum Kind
    {
        NONE, OUTPUT, ZONE, PATH
    }

    private enum Tool
    {
        SELECT, DRAW_ZONE, DRAW_PATH
    }

    private enum Drag
    {
        NONE, CORNER, OUTPUT, VERTEX, SHAPE, PAN
    }

}
