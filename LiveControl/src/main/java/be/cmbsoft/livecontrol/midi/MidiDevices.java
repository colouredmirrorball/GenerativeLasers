package be.cmbsoft.livecontrol.midi;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Device name helpers. One controller shows up under several names: on Windows its ports are called e.g.
 * "Launchpad Pro", "MIDIIN2 (Launchpad Pro)" and "MIDIOUT2 (Launchpad Pro)", and some drivers number them
 * ("2- APC MINI"). The device key is what's left without those additions, in lower case, so inputs and outputs of the
 * same device can be paired (for LED feedback) and mappings keep working when the port number changes.
 */
public final class MidiDevices
{
    private static final Pattern WINDOWS_PORT = Pattern.compile("^MIDI(?:IN|OUT)\\d+ \\((.*)\\)$",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBERED     = Pattern.compile("^\\d+-\\s*(.*)$");

    private MidiDevices()
    {
    }

    /**
     * The display name in lower case, the same for all ports of a device. Null stays null (any device).
     */
    public static String deviceKey(String name)
    {
        String display = displayName(name);
        return display == null ? null : display.toLowerCase(Locale.ROOT);
    }

    /**
     * The name without port additions, e.g. "Launchpad Pro" for "MIDIIN2 (Launchpad Pro)". Null stays null.
     */
    public static String displayName(String name)
    {
        if (name == null)
        {
            return null;
        }
        String  result  = name.trim();
        Matcher matcher = WINDOWS_PORT.matcher(result);
        if (matcher.matches())
        {
            result = matcher.group(1).trim();
        }
        matcher = NUMBERED.matcher(result);
        if (matcher.matches())
        {
            result = matcher.group(1).trim();
        }
        return result;
    }

}
