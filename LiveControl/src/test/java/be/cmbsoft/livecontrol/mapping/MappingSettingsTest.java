package be.cmbsoft.livecontrol.mapping;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.livecontrol.settings.Settings;
import be.cmbsoft.livecontrol.settings.SettingsLoader;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MappingSettingsTest
{
    private final ObjectMapper mapper = SettingsLoader.createMapper();
    @TempDir
    Path folder;

    @Test
    void theMappingIsSavedAndLoaded() throws IOException
    {
        Settings        settings = new Settings();
        MappingSettings mapping  = settings.getMapping();
        mapping.setSceneAspect(4f / 3f);
        mapping.setBlendMode(BlendMode.SPLIT);
        OutputPlacement placement = new OutputPlacement();
        placement.setMapped(true);
        placement.getCorners().getFirst().set(-0.9f, 0.95f);
        mapping.getPlacements().put("etherdream:ABC", placement);
        mapping.getDarkZones().add(new DarkZone("Window", List.of(new ScenePoint(0, 0), new ScenePoint(0.2f, 0),
            new ScenePoint(0.2f, -0.3f))));
        AnimationPath path = new AnimationPath("Cornice", List.of(new ScenePoint(-1, 0.8f), new ScenePoint(1, 0.8f)));
        path.setMode(AnimationPath.Mode.DASHES);
        path.setColour(0x123456);
        mapping.getPaths().add(path);

        Path file = folder.resolve("settings.json");
        mapper.writeValue(file.toFile(), settings);
        SettingsLoader.Result result = SettingsLoader.load(mapper, file.toFile());

        assertEquals(List.of(), result.problems());
        MappingSettings loaded = result.settings().getMapping();
        assertEquals(4f / 3f, loaded.getSceneAspect(), 1e-6f);
        assertEquals(BlendMode.SPLIT, loaded.getBlendMode());
        OutputPlacement loadedPlacement = loaded.getPlacements().get("etherdream:ABC");
        assertNotNull(loadedPlacement);
        assertTrue(loadedPlacement.isMapped());
        assertEquals(-0.9f, loadedPlacement.getCorners().getFirst().getX(), 1e-6f);
        assertEquals("Window", loaded.getDarkZones().getFirst().getName());
        assertEquals(3, loaded.getDarkZones().getFirst().getPoints().size());
        assertEquals(AnimationPath.Mode.DASHES, loaded.getPaths().getFirst().getMode());
        assertEquals(0x123456, loaded.getPaths().getFirst().getColour());
    }

    @Test
    void settingsFromBeforeMappingGetAnEmptyScene() throws IOException
    {
        Path file = folder.resolve("settings.json");
        Files.writeString(file, "{\"matrixRows\": 3}");
        SettingsLoader.Result result = SettingsLoader.load(mapper, file.toFile());
        assertEquals(List.of(), result.problems());
        MappingSettings mapping = result.settings().getMapping();
        assertTrue(mapping.getPlacements().isEmpty());
        assertTrue(mapping.getDarkZones().isEmpty());
        assertEquals(BlendMode.FEATHER, mapping.getBlendMode());
    }

    @Test
    void aPlacementWithoutFourCornersGetsTheDefault() throws IOException
    {
        OutputPlacement placement = mapper.readValue("{\"mapped\": true, \"corners\": [{\"x\": 0, \"y\": 0}]}",
            OutputPlacement.class);
        assertEquals(4, placement.getCorners().size());
        assertTrue(QuadGeometry.isValid(placement.getFlatCorners()));
    }

    @Test
    void copyFromTakesOverEverything() throws IOException
    {
        MappingSettings original = new MappingSettings();
        original.getDarkZones().add(new DarkZone("Door", List.of(new ScenePoint(0, 0), new ScenePoint(1, 0),
            new ScenePoint(1, 1))));
        String          snapshot = mapper.writeValueAsString(original);
        MappingSettings target   = new MappingSettings();
        target.copyFrom(mapper.readValue(snapshot, MappingSettings.class));
        assertEquals("Door", target.getDarkZones().getFirst().getName());
    }

    @Test
    void defaultCornersAreValidQuads()
    {
        for (int index = 0; index < 10; index++)
        {
            assertTrue(QuadGeometry.isValid(ScenePoint.flatten(OutputPlacement.defaultCorners(index))));
        }
        assertTrue(QuadGeometry.isValid(ScenePoint.flatten(OutputPlacement.sceneCorners())));
    }

    @Test
    void aCornerCantBeDraggedIntoAMirroredOrConcaveShape()
    {
        List<ScenePoint> corners = OutputPlacement.sceneCorners();
        // Drag the upper left corner past the lower right one
        QuadGeometry.moveCorner(corners, OutputPlacement.UPPER_LEFT, 2, -2);
        assertTrue(QuadGeometry.isValid(ScenePoint.flatten(corners)));
        assertFalse(corners.getFirst().getX() > 1 && corners.getFirst().getY() < -1);
    }

    @Test
    void sceneGridOfAnOutputStaysInsideItsFrame()
    {
        OutputPlacement placement = new OutputPlacement();
        placement.setCorners(List.of(new ScenePoint(0, 0.9f), new ScenePoint(0.9f, 0.7f), new ScenePoint(0.8f, -0.8f),
            new ScenePoint(-0.1f, -0.6f)));
        ProjectionMapper.Mapped mapped = ProjectionMapper.createMapped("a", 1, placement);
        List<IldaPoint>         frame  = TestPattern.SCENE_GRID.generate(null, 1, 0xFFFFFF, mapped);
        assertFalse(frame.isEmpty());
        for (IldaPoint point : frame)
        {
            assertTrue(Math.abs(point.getX()) <= 1 && Math.abs(point.getY()) <= 1);
        }
        assertTrue(frame.stream().anyMatch(point -> !point.isBlanked()));
    }

    @Test
    void identifyDrawsTheNumber()
    {
        List<IldaPoint> twelve = TestPattern.IDENTIFY.generate(null, 12, 0xFF0000, null);
        // The border plus 1 (2 segments) and 2 (5 segments)
        long lines = twelve.stream().filter(IldaPoint::isBlanked).count();
        assertEquals(1 + 2 + 5, lines);
    }

    @Test
    void patternsThatNeedMappingFallBackToTheGrid()
    {
        List<IldaPoint> zones = TestPattern.ZONES.generate(null, 1, 0xFFFFFF, null);
        List<IldaPoint> grid  = TestPattern.GRID.generate(null, 1, 0xFFFFFF, null);
        assertEquals(grid.size(), zones.size());
    }

}
