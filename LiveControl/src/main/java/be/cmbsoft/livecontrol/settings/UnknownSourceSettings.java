package be.cmbsoft.livecontrol.settings;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Stands in for a source in the settings file of a type this version doesn't know (removed, renamed, or from a newer
 * version): its row is left empty instead of the whole source list failing to load. Never written: an empty row is
 * saved as an empty source.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UnknownSourceSettings() implements SourceSettings
{
}
