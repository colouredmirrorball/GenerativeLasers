package be.cmbsoft.livecontrol.settings;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.livecontrol.sources.OscillabstractSourceWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsLoaderTest
{
    @TempDir
    Path folder;

    private ObjectMapper mapper;
    private File         file;

    @BeforeEach
    void setUp()
    {
        mapper = SettingsLoader.createMapper();
        file = folder.resolve("settings.json").toFile();
    }

    @Test
    void aValidFileLoadsWithoutBackup() throws IOException
    {
        Settings settings = new Settings();
        settings.setMatrixRows(5);
        SettingsLoader.Result result = load(mapper.writeValueAsString(settings));
        assertTrue(result.loaded());
        assertEquals(List.of(), result.problems());
        assertNull(result.backup());
        assertEquals(5, result.settings().getMatrixRows());
        assertEquals(List.of(), backups());
    }

    private SettingsLoader.Result load(String json) throws IOException
    {
        Files.writeString(file.toPath(), json);
        return SettingsLoader.load(mapper, file);
    }

    private List<Path> backups() throws IOException
    {
        try (var files = Files.list(folder))
        {
            return files.filter(path -> path.getFileName().toString().startsWith("settings-error-")).toList();
        }
    }

    @Test
    void noFileGivesDefaults()
    {
        SettingsLoader.Result result = SettingsLoader.load(mapper, file);
        assertFalse(result.loaded());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void unknownElementsAndFieldsAreLeftOutAndTheRestIsKept() throws IOException
    {
        SettingsLoader.Result result = load("""
            {
              "matrixRows": 6,
              "someFieldFromAnotherVersion": [1, 2, 3],
              "sources": [
                {"type": "oscillabstract", "workspaces": [{
                  "name": "Lights",
                  "elements": [
                    {"type": "constant", "@id": 1, "name": "Constant", "x": 0, "y": 0, "removedField": true},
                    {"type": "midiout", "@id": 2, "name": "MIDI out", "x": 200, "y": 0, "device": "APC"},
                    {"type": "output", "@id": 3, "name": "Output", "x": 400, "y": 0}
                  ],
                  "connections": [
                    {"type": "FLOAT", "outElement": 1, "outName": "Output", "inElement": 2, "inName": "Value"}
                  ]
                }]},
                {"type": "laserCannon", "power": 9000},
                {"type": "empty"}
              ]
            }
            """);
        assertTrue(result.loaded());
        Settings settings = result.settings();
        assertEquals(6, settings.getMatrixRows());
        assertEquals(3, settings.getSources().size(), "the rows stay where they were");
        assertInstanceOf(UnknownSourceSettings.class, settings.getSources().get(1));
        Workspace workspace = ((OscillabstractSourceWrapper.OscillabstractSourceSettings) settings.getSources()
                                                                                                  .get(0)).workspaces()
                                                                                                          .get(0);
        assertTrue(workspace.hasUnknownElements());
        workspace.initialiseLoadedElements();
        assertEquals(2, workspace.getElements().size(), "the MIDI out element is left out");
        assertEquals(List.of(), workspace.getConnections(), "with its connection");
        assertEquals(2, result.problems().size(), result.problems().toString());
        assertNotNull(result.backup());
        assertEquals(List.of(result.backup()), backups());
    }

    @Test
    void aSettingThatCantBeReadKeepsItsDefaultAndTheOthersLoad() throws IOException
    {
        SettingsLoader.Result result = load("""
            {"matrixRows": 6, "matrixEffects": "lots", "audioInputDevice": "Line in"}
            """);
        assertTrue(result.loaded());
        assertEquals(6, result.settings().getMatrixRows());
        assertEquals(new Settings().getMatrixEffects(), result.settings().getMatrixEffects());
        assertEquals("Line in", result.settings().getAudioInputDevice());
        assertTrue(result.problems().stream().anyMatch(problem -> problem.contains("\"matrixEffects\"")),
            result.problems().toString());
        assertNotNull(result.backup());
    }

    @Test
    void aBrokenFileGivesDefaultsButIsBackedUp() throws IOException
    {
        SettingsLoader.Result result = load("{\"matrixRows\": 6, ");
        assertFalse(result.loaded());
        assertEquals(new Settings().getMatrixRows(), result.settings().getMatrixRows());
        assertEquals(1, backups().size());
        assertEquals("{\"matrixRows\": 6, ", Files.readString(backups().get(0)));
    }

}
