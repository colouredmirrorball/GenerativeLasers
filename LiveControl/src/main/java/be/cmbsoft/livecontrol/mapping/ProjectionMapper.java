package be.cmbsoft.livecontrol.mapping;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.OutputManager;
import com.fasterxml.jackson.databind.ObjectMapper;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * Sends the frames of the matrix output columns to the lasers, with projection mapping in between.
 * <p>
 * The scene is a virtual output ({@link OutputManager#SCENE_ID}) that can be put in a matrix output slot like a laser.
 * What's sent to it is drawn in scene coordinates, and every mapped output gets the part of it that it covers,
 * corrected for where it is (see {@link OutputPlacement}). Then, for every mapped output:
 * <ul>
 *     <li>where mapped outputs overlap, they share the scene as the {@link BlendMode} says;</li>
 *     <li>nothing is drawn inside a {@link DarkZone}, whatever the output was sent: the scene, its own slot's frame
 *     or a test pattern;</li>
 *     <li>a test pattern, while it's on, replaces everything else.</li>
 * </ul>
 * A laser can be in a slot of its own and mapped at the same time: it then draws both. Outputs that aren't mapped work
 * as they always did.
 * <p>
 * Runs on the draw thread, like the matrix.
 */
public class ProjectionMapper
{
    /**
     * Colours to tell the outputs apart in the editor and in the {@link TestPattern#IDENTIFY} pattern, by output
     * number. No red: that's for dark zones.
     */
    public static final int[] OUTPUT_COLOURS = {0x40A0FF, 0xFFA020, 0x40E060, 0xE040E0, 0xFFE030, 0x30E0E0,
        0x9060FF, 0xA0FF40};

    // Points of a blended line are added until the blend changes less than this between them
    private static final float BLEND_TOLERANCE = 0.02f;
    private static final int   MAX_BLEND_DEPTH = 6;
    private static final float MIN_BLEND_STEP  = 0.004f;
    // Fainter than this is switched off
    private static final float MIN_WEIGHT      = 1 / 255f;

    private final MappingSettings          settings;
    private final OutputManager            outputManager;
    private final ObjectMapper             objectMapper;
    private final Map<String, TestPattern> testPatterns = new LinkedHashMap<>();
    // Outputs that were sent something last frame, so they're blanked once when they're no longer
    private final Set<String>              active       = new HashSet<>();
    // What outputs get when there's nothing to draw: one blanked point in the centre
    private final List<IldaPoint>          idleFrame    = List.of(new IldaPoint(0, 0, 0, 1, 1, 1, true));
    private       List<IldaPoint>          lastScene    = List.of();

    public ProjectionMapper(MappingSettings settings, OutputManager outputManager, ObjectMapper objectMapper)
    {
        this.settings = settings;
        this.outputManager = outputManager;
        this.objectMapper = objectMapper;
    }

    private static boolean hasLitPoint(List<IldaPoint> points)
    {
        for (IldaPoint point : points)
        {
            if (!point.isBlanked())
            {
                return true;
            }
        }
        return false;
    }

    private static Mapped find(List<Mapped> mapped, String id)
    {
        for (Mapped each : mapped)
        {
            if (each.id().equals(id))
            {
                return each;
            }
        }
        return null;
    }

    /**
     * Blanks what a frame in the output's own coordinates would draw in the dark zones: the frame is taken to the
     * scene, clipped there and brought back.
     */
    private static List<IldaPoint> blankZonesInFrame(List<IldaPoint> frame, Mapped mapped, Region zones)
    {
        if (zones.isEmpty() || frame.isEmpty())
        {
            return frame;
        }
        List<IldaPoint> inScene = new ArrayList<>(frame.size());
        float[]         out     = new float[2];
        for (IldaPoint point : frame)
        {
            IldaPoint copy = new IldaPoint(point);
            // What a laser can't reach, it draws on the edge of its frame (see LaserOutput)
            float x = Math.clamp(point.getX(), -1f, 1f);
            float y = Math.clamp(point.getY(), -1f, 1f);
            if (mapped.toScene().apply(x, y, out))
            {
                copy.setPosition(out[0], out[1], point.getZ());
            }
            inScene.add(copy);
        }
        return mapPoints(FrameClipper.blankInside(inScene, zones), mapped.toLaser());
    }

    /**
     * The part of the scene an output covers, blended with the other mapped outputs, in the output's own coordinates.
     */
    static List<IldaPoint> sceneToFrame(MappingSettings settings, List<IldaPoint> scene, Mapped mapping,
        List<Mapped> mapped)
    {
        List<IldaPoint> covered = FrameClipper.blankInside(scene, mapping.area().complement());
        if (settings.getBlendMode() != BlendMode.ADDITIVE && mapped.size() > 1)
        {
            covered = blend(settings, covered, mapping, mapped);
        }
        return mapPoints(covered, mapping.toLaser());
    }

    /**
     * Copies of the points, mapped with the homography and kept inside a laser's frame. Points that can't be mapped
     * keep their position but are blanked.
     */
    static List<IldaPoint> mapPoints(List<IldaPoint> points, Homography homography)
    {
        List<IldaPoint> result = new ArrayList<>(points.size());
        float[]         out    = new float[2];
        for (IldaPoint point : points)
        {
            IldaPoint copy = new IldaPoint(point);
            if (homography.apply(point.getX(), point.getY(), out))
            {
                copy.setPosition(Math.clamp(out[0], -1f, 1f), Math.clamp(out[1], -1f, 1f), point.getZ());
            }
            else
            {
                copy.setBlanked(true);
            }
            result.add(copy);
        }
        return result;
    }

    /**
     * Dims the points of the scene (clipped to what the output covers) to the output's share of every one of them.
     * Where the share changes along a line, points are added so the change follows the blend instead of the line.
     */
    private static List<IldaPoint> blend(MappingSettings settings, List<IldaPoint> points, Mapped mapping,
        List<Mapped> mapped)
    {
        List<IldaPoint> result         = new ArrayList<>(points.size() * 2);
        IldaPoint       previous       = null;
        float           previousWeight = 0;
        for (IldaPoint point : points)
        {
            float weight = weightAt(settings, mapping, mapped, point.getX(), point.getY());
            if (!point.isBlanked() && previous != null)
            {
                subdivide(settings, previous, point, previousWeight, weight, 0, mapping, mapped, result);
            }
            result.add(dimmed(point, point, weight));
            previous = point;
            previousWeight = weight;
        }
        return result;
    }

    private static void subdivide(MappingSettings settings, IldaPoint from, IldaPoint to, float fromWeight,
        float toWeight, int depth, Mapped mapping, List<Mapped> mapped, List<IldaPoint> result)
    {
        float dx = to.getX() - from.getX();
        float dy = to.getY() - from.getY();
        if (depth >= MAX_BLEND_DEPTH || dx * dx + dy * dy < MIN_BLEND_STEP * MIN_BLEND_STEP)
        {
            return;
        }
        IldaPoint middle       = FrameClipper.between(from, to, 0.5f);
        float     middleWeight = weightAt(settings, mapping, mapped, middle.getX(), middle.getY());
        if (Math.abs(fromWeight - toWeight) < BLEND_TOLERANCE
            && Math.abs(middleWeight - (fromWeight + toWeight) / 2) < BLEND_TOLERANCE)
        {
            return;
        }
        subdivide(settings, from, middle, fromWeight, middleWeight, depth + 1, mapping, mapped, result);
        result.add(dimmed(middle, to, middleWeight));
        subdivide(settings, middle, to, middleWeight, toWeight, depth + 1, mapping, mapped, result);
    }

    /**
     * A copy of a point, in the colour of another (the line it's on is drawn in that one's colour) dimmed by the
     * weight. Blanked when that leaves nothing.
     */
    private static IldaPoint dimmed(IldaPoint point, IldaPoint colourOf, float weight)
    {
        IldaPoint copy = new IldaPoint(point);
        if (point.isBlanked())
        {
            return copy;
        }
        if (weight < MIN_WEIGHT)
        {
            copy.setBlanked(true);
            return copy;
        }
        int colour = colourOf.getColour();
        copy.setColour(Math.round(((colour >> 16) & 0xFF) * weight), Math.round(((colour >> 8) & 0xFF) * weight),
            Math.round((colour & 0xFF) * weight));
        return copy;
    }

    public MappingSettings getSettings()
    {
        return settings;
    }

    /**
     * The frames for every matrix output column, see {@link be.cmbsoft.livecontrol.Matrix#update()}: sends them on to
     * the outputs in those slots and to the scene, and the scene to the mapped outputs. An empty frame means nothing
     * is patched to that column.
     */
    public void route(List<List<IldaPoint>> slotFrames)
    {
        List<IldaPoint>              scene  = new ArrayList<>();
        Map<String, List<IldaPoint>> direct = new HashMap<>();
        for (int slot = 0; slot < slotFrames.size(); slot++)
        {
            String          id    = outputManager.getSlot(slot);
            List<IldaPoint> frame = slotFrames.get(slot);
            if (OutputManager.SCENE_ID.equals(id))
            {
                scene.addAll(frame);
            }
            else if (outputManager.getOutput(id) != null)
            {
                direct.put(id, frame);
            }
            else
            {
                // An empty slot: nothing to send to, but it still shows what it would get
                LaserOutputWrapper placeholder = outputManager.getSlotOutput(slot);
                placeholder.project(frame.isEmpty() ? idleFrame : new CopyOnWriteArrayList<>(
                    placeholder.optimise(frame)));
            }
        }
        lastScene = scene;
        outputManager.getSceneOutput().project(scene.isEmpty() ? idleFrame : new CopyOnWriteArrayList<>(scene));

        List<Mapped> mapped = getMappedOutputs();
        Region       zones  = getDarkZoneRegion();
        // The dark zones are the same for every output: blank the scene once
        List<IldaPoint> sceneZoned = scene.isEmpty() ? scene : FrameClipper.blankInside(scene, zones);
        for (String id : outputManager.getConfiguredIds())
        {
            LaserOutputWrapper output  = outputManager.getOutput(id);
            Mapped             mapping = find(mapped, id);
            TestPattern        pattern = testPatterns.get(id);
            boolean            inSlot  = direct.containsKey(id);
            if (!inSlot && mapping == null && pattern == null)
            {
                if (active.remove(id))
                {
                    output.project(List.of());
                }
                continue;
            }
            active.add(id);

            List<IldaPoint> own = pattern != null
                ? pattern.generate(this, getNumber(id), getColour(id), mapping)
                : direct.getOrDefault(id, List.of());
            List<IldaPoint> points;
            if (mapping == null)
            {
                points = new ArrayList<>(own);
            }
            else
            {
                points = new ArrayList<>(blankZonesInFrame(own, mapping, zones));
                if (pattern == null && !sceneZoned.isEmpty())
                {
                    points.addAll(sceneToFrame(settings, sceneZoned, mapping, mapped));
                }
            }
            output.project(hasLitPoint(points) ? new CopyOnWriteArrayList<>(output.optimise(points)) : idleFrame);
        }
    }

    /**
     * The output with that id as it's mapped, or null when it isn't.
     */
    public Mapped getMapped(String id)
    {
        OutputPlacement placement = settings.getPlacements().get(id);
        return placement != null && placement.isMapped() && outputManager.isConfigured(id) ? toMapped(id, placement)
            : null;
    }

    private Mapped toMapped(String id, OutputPlacement placement)
    {
        return createMapped(id, getNumber(id), placement);
    }

    /**
     * An output as it's mapped by a placement, null when the placement isn't a quadrilateral.
     */
    static Mapped createMapped(String id, int number, OutputPlacement placement)
    {
        float[]    corners = placement.getFlatCorners();
        Homography toScene = Homography.fromFrame(corners);
        Homography toLaser = toScene == null ? null : toScene.inverse();
        if (toLaser == null)
        {
            return null;
        }
        return new Mapped(id, number, placement, toScene, toLaser, Region.polygon(corners));
    }

    /**
     * The output's number, from 1: its place among the configured outputs. 0 for an output that isn't configured.
     */
    public int getNumber(String id)
    {
        return outputManager.getConfiguredIds().indexOf(id) + 1;
    }

    /**
     * Where an output is in the scene; an output that doesn't have a placement yet gets one (not mapped).
     */
    public OutputPlacement getPlacement(String id)
    {
        return settings.getPlacements().computeIfAbsent(id, key ->
        {
            OutputPlacement placement = new OutputPlacement();
            placement.setCorners(OutputPlacement.defaultCorners(settings.getPlacements().size()));
            return placement;
        });
    }

    /**
     * The output's colour, 0xRRGGBB, see {@link #OUTPUT_COLOURS}.
     */
    public int getColour(String id)
    {
        int number = getNumber(id);
        return OUTPUT_COLOURS[Math.floorMod(number - 1, OUTPUT_COLOURS.length)];
    }

    /**
     * Whether a position in the scene can be lit: a mapped output covers it and it's not in a dark zone.
     */
    public boolean isLit(float x, float y)
    {
        return getLitArea().contains(x, y);
    }

    /**
     * The part of the scene that can be lit as it is now, to test many positions against at once. It doesn't follow
     * later changes.
     */
    public LitArea getLitArea()
    {
        return new LitArea(getDarkZoneRegion(), Region.union(getMappedOutputs().stream().map(Mapped::area).toList()));
    }

    /**
     * All enabled dark zones together.
     */
    public Region getDarkZoneRegion()
    {
        List<Region> regions = new ArrayList<>();
        for (DarkZone zone : settings.getDarkZones())
        {
            if (zone.isEnabled())
            {
                regions.add(zone.toRegion());
            }
        }
        return Region.union(regions);
    }

    /**
     * The mapped outputs that exist (are configured) and have a placement that makes sense, in output order.
     */
    public List<Mapped> getMappedOutputs()
    {
        List<Mapped> mapped = new ArrayList<>();
        for (String id : outputManager.getConfiguredIds())
        {
            OutputPlacement placement = settings.getPlacements().get(id);
            if (placement != null && placement.isMapped())
            {
                Mapped each = toMapped(id, placement);
                if (each != null)
                {
                    mapped.add(each);
                }
            }
        }
        return mapped;
    }

    /**
     * An output's share of the scene at a position: 1 when it draws it on its own, 0 when it doesn't draw it.
     */
    public float weightAt(Mapped mapping, float x, float y)
    {
        return weightAt(settings, mapping, getMappedOutputs(), x, y);
    }

    /**
     * An output's share of the scene at a position, among the mapped outputs, as the settings' blend mode says.
     */
    static float weightAt(MappingSettings settings, Mapped mapping, List<Mapped> mapped, float x, float y)
    {
        float own = edgeDistance(mapping, x, y);
        if (own < 0)
        {
            return 0;
        }
        return switch (settings.getBlendMode())
        {
            case ADDITIVE -> 1;
            case SPLIT ->
            {
                for (Mapped other : mapped)
                {
                    if (other.number() == mapping.number())
                    {
                        continue;
                    }
                    float theirs = edgeDistance(other, x, y);
                    // The output it's furthest inside of draws it; on a tie, the one with the lowest number
                    if (theirs > own || (theirs == own && other.number() < mapping.number()))
                    {
                        yield 0;
                    }
                }
                yield 1;
            }
            case FEATHER ->
            {
                float mine  = feather(settings, own);
                float total = mine;
                for (Mapped other : mapped)
                {
                    if (other.number() != mapping.number())
                    {
                        float theirs = edgeDistance(other, x, y);
                        if (theirs >= 0)
                        {
                            total += feather(settings, theirs);
                        }
                    }
                }
                yield mine / total;
            }
        };
    }

    /**
     * How far inside an output's frame a scene position is: 0 on its edge, 1 in its centre, below 0 outside it.
     */
    private static float edgeDistance(Mapped mapping, float x, float y)
    {
        float[] out = new float[2];
        if (!mapping.toLaser().apply(x, y, out))
        {
            return -1;
        }
        return Math.min(1 - Math.abs(out[0]), 1 - Math.abs(out[1]));
    }

    /**
     * How far a feathered output is faded in at a distance from its edge. Never quite 0, so a position only one output
     * covers always gets it all.
     */
    private static float feather(MappingSettings settings, float edgeDistance)
    {
        float t = Math.clamp(edgeDistance / settings.getBlendWidth(), 0f, 1f);
        return 1e-4f + t * t * (3 - 2 * t);
    }

    /**
     * The test pattern an output shows, null when it shows its content.
     */
    public TestPattern getTestPattern(String id)
    {
        return testPatterns.get(id);
    }

    /**
     * Shows a test pattern on an output instead of its content, or its content again for null. Not saved: outputs
     * always start with their content.
     */
    public void setTestPattern(String id, TestPattern pattern)
    {
        if (pattern == null)
        {
            if (testPatterns.remove(id) != null)
            {
                log("Test pattern off for " + outputManager.getLabel(id));
            }
        }
        else if (outputManager.ensureConfigured(id) && testPatterns.put(id, pattern) != pattern)
        {
            log("Test pattern " + pattern.getLabel() + " on " + outputManager.getLabel(id));
        }
    }

    public boolean hasTestPatterns()
    {
        return !testPatterns.isEmpty();
    }

    public void stopAllTestPatterns()
    {
        testPatterns.clear();
    }

    /**
     * What was last sent to the scene, in scene coordinates.
     */
    public List<IldaPoint> getLastScene()
    {
        return lastScene;
    }

    /**
     * The mapping settings as text, to undo to, see {@link #restore(String)}.
     */
    public String snapshot()
    {
        try
        {
            return objectMapper.writeValueAsString(settings);
        }
        catch (Exception e)
        {
            throw new IllegalStateException("Could not copy the mapping settings", e);
        }
    }

    /**
     * Puts the mapping settings back the way they were in a {@link #snapshot()}.
     */
    public void restore(String snapshot)
    {
        try
        {
            settings.copyFrom(objectMapper.readValue(snapshot, MappingSettings.class));
        }
        catch (Exception e)
        {
            throw new IllegalStateException("Could not restore the mapping settings", e);
        }
    }

    /**
     * An output that's mapped into the scene, with what's needed to map points to and from it.
     *
     * @param number  the output's number, from 1, see {@link #getNumber(String)}
     * @param toScene from the output's frame to the scene
     * @param toLaser from the scene to the output's frame
     * @param area    what it covers in the scene
     */
    public record Mapped(String id, int number, OutputPlacement placement, Homography toScene, Homography toLaser,
                         Region area) {}

    /**
     * What mapped outputs cover, minus the dark zones.
     */
    public record LitArea(Region zones, Region covered)
    {
        public boolean contains(float x, float y)
        {
            return covered.contains(x, y) && !zones.contains(x, y);
        }

    }

}
