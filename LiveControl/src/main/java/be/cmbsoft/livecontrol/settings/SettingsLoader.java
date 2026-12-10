package be.cmbsoft.livecontrol.settings;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.livecontrol.sources.OscillabstractSourceWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Reads the settings file so that what's still valid survives an update that made other parts of it outdated:
 * <ul>
 *     <li>Fields this version doesn't know are skipped (the object mapper must not fail on unknown properties).</li>
 *     <li>Oscillabstract elements and sources of types this version doesn't know are left out (see
 *     {@link be.cmbsoft.ildaviewer.oscillabstract.elements.UnknownElement} and {@link UnknownSourceSettings}).</li>
 *     <li>When the file still can't be read as a whole, it's read setting by setting (each top-level field of the
 *     file), and the settings that fail keep their defaults.</li>
 * </ul>
 * Whenever something was left out, the file is first copied next to it as settings-error-(date and time).json, so
 * the next save, which only writes what was understood, doesn't lose anything for good.
 */
public final class SettingsLoader
{
    private static final DateTimeFormatter BACKUP_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final int               MAX_MESSAGE = 300;

    private SettingsLoader()
    {
    }

    /**
     * The mapper to read and write the settings with. It skips fields this version doesn't know: settings files from
     * older (or newer) versions may have them.
     */
    public static ObjectMapper createMapper()
    {
        ObjectMapper mapper = new ObjectMapper();
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        SimpleModule module = new SimpleModule();
        module.addKeyDeserializer(ChannelAndNote.class, new ChannelAndNote.ChannelAndNoteDeserialiser());
        mapper.registerModule(module);
        return mapper;
    }

    /**
     * Reads the settings file.
     *
     * @param mapper The mapper the settings are read and written with, see {@link #createMapper()}.
     * @return The settings, which are defaults when the file doesn't exist or couldn't be read at all.
     */
    public static Result load(ObjectMapper mapper, File file)
    {
        if (!file.exists())
        {
            return new Result(new Settings(), false, List.of(), null);
        }
        List<String> problems = new ArrayList<>();
        Settings     settings;
        boolean      loaded   = true;
        try
        {
            settings = mapper.readValue(file, Settings.class);
        }
        catch (IOException wholeFile)
        {
            problems.add("The settings couldn't be read as a whole: " + message(wholeFile));
            try
            {
                settings = loadSettingBySetting(mapper, mapper.readTree(file), problems);
            }
            catch (IOException | RuntimeException notJson)
            {
                problems.add("The file isn't valid JSON, starting from the defaults: " + message(notJson));
                settings = new Settings();
                loaded = false;
            }
        }
        if (loaded)
        {
            problems.addAll(leftOut(settings));
        }
        Path backup = null;
        if (!problems.isEmpty())
        {
            backup = backup(file, problems);
        }
        return new Result(settings, loaded, List.copyOf(problems), backup);
    }

    private static String message(Exception e)
    {
        String text = e instanceof JsonProcessingException json ? json.getOriginalMessage() : e.getMessage();
        if (text == null)
        {
            text = e.getClass().getSimpleName();
        }
        text = text.replaceAll("\\s+", " ");
        return text.length() > MAX_MESSAGE ? text.substring(0, MAX_MESSAGE) + "..." : text;
    }

    /**
     * Applies every top-level field of the file to default settings on its own, skipping those that fail.
     */
    private static Settings loadSettingBySetting(ObjectMapper mapper, JsonNode tree, List<String> problems)
    {
        if (!(tree instanceof ObjectNode object))
        {
            throw new IllegalArgumentException("the file doesn't hold an object");
        }
        Settings                              settings = new Settings();
        Iterator<Map.Entry<String, JsonNode>> fields   = object.fields();
        while (fields.hasNext())
        {
            Map.Entry<String, JsonNode> field  = fields.next();
            ObjectNode                  single = mapper.createObjectNode();
            single.set(field.getKey(), field.getValue());
            try
            {
                mapper.readerForUpdating(settings).readValue(single);
            }
            catch (IOException | RuntimeException e)
            {
                problems.add("Skipped the setting \"" + field.getKey() + "\", it keeps its default: " + message(e));
            }
        }
        return settings;
    }

    /**
     * What was left out of the workspaces and sources because this version doesn't know its type.
     */
    private static List<String> leftOut(Settings settings)
    {
        List<String>         problems   = new ArrayList<>();
        List<Workspace>      workspaces = new ArrayList<>();
        List<SourceSettings> sources    = settings.getSources() == null ? List.of() : settings.getSources();
        for (int row = 0; row < sources.size(); row++)
        {
            SourceSettings source = sources.get(row);
            if (source instanceof UnknownSourceSettings)
            {
                problems.add("Source " + (row + 1) + " is of a type this version doesn't know: it's left empty");
            }
            else if (
                source instanceof OscillabstractSourceWrapper.OscillabstractSourceSettings(List<Workspace> workspaces1)
                && workspaces1 != null)
            {
                workspaces.addAll(workspaces1);
            }
        }
        if (settings.getMatrixEffectWorkspaces() != null)
        {
            workspaces.addAll(settings.getMatrixEffectWorkspaces());
        }
        workspaces.stream().filter(Objects::nonNull).filter(Workspace::hasUnknownElements).forEach(workspace ->
            problems.add("Workspace " + workspace.getName()
                + " has elements of types this version doesn't know: they're left out"));
        return problems;
    }

    /**
     * Copies the file to settings-error-(date and time).json next to it.
     *
     * @return The backup, null when it couldn't be made.
     */
    private static Path backup(File file, List<String> problems)
    {
        Path   original = file.toPath().toAbsolutePath();
        String name     = original.getFileName().toString();
        int    dot      = name.lastIndexOf('.');
        String base = (dot < 0 ? name : name.substring(0, dot)) + "-error-" + LocalDateTime.now().format(
            BACKUP_TIME);
        String extension = dot < 0 ? "" : name.substring(dot);
        String backup    = base + extension;
        // Another one in the same second: number it
        for (int n = 2; Files.exists(original.resolveSibling(backup)); n++)
        {
            backup = base + "-" + n + extension;
        }
        try
        {
            return Files.copy(original, original.resolveSibling(backup));
        }
        catch (IOException e)
        {
            problems.add("Could not back up the settings file to " + backup + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * @param settings The settings to use.
     * @param loaded   Whether they come from the file (maybe partly); false for defaults.
     * @param problems What was left out or went wrong, for the log; empty when everything was read.
     * @param backup   Where the file was copied to because something was left out, null when it wasn't.
     */
    public record Result(Settings settings, boolean loaded, List<String> problems, Path backup) {}

}
