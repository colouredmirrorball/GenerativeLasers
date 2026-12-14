package be.cmbsoft.livecontrol.midi;

/**
 * The things MIDI controls can be mapped to, as the strings stored in {@link MidiMapping#getTarget()}:
 * <ul>
 *     <li>{@code cell:<row>:<column>}: a matrix cell, columns counting the effect columns first, then the outputs.
 *     Pressing enables it in flash mode (releasing disables it), otherwise pressing toggles it.</li>
 *     <li>{@code param:<name>}: a parameter, set to the raw value (0 to 127) of the control.</li>
 *     <li>{@code intensity:<slot>}: the intensity of the output in a matrix output slot, 0 to 127 is off to full.</li>
 *     <li>{@code source-next:<row>}, {@code source-previous:<row>}: the next or previous frame or file of a row's
 *     source.</li>
 *     <li>{@code recording:<index>}: plays or stops a recording.</li>
 *     <li>{@code flash}, {@code record}, {@code undo}, {@code redo}, {@code halt}: buttons, see the constants.</li>
 *     <li>{@code bpm-tap}, {@code bpm-halve}, {@code bpm-double}, {@code bpm-auto}: the BPM panel: tap the tempo,
 *     halve or double it, switch between manual and auto mode.</li>
 * </ul>
 * Rows, columns, slots and indices count from 0.
 */
public final class MidiTarget
{
    public static final String FLASH  = "flash";
    public static final String RECORD = "record";
    public static final String UNDO   = "undo";
    public static final String REDO   = "redo";
    public static final String HALT   = "halt";

    public static final String BPM_TAP    = "bpm-tap";
    public static final String BPM_HALVE  = "bpm-halve";
    public static final String BPM_DOUBLE = "bpm-double";
    public static final String BPM_AUTO   = "bpm-auto";

    public static final String CELL            = "cell";
    public static final String PARAM           = "param";
    public static final String INTENSITY       = "intensity";
    public static final String SOURCE_NEXT     = "source-next";
    public static final String SOURCE_PREVIOUS = "source-previous";
    public static final String RECORDING       = "recording";

    private MidiTarget()
    {
    }

    public static String cell(int row, int column)
    {
        return CELL + ":" + row + ":" + column;
    }

    public static String param(String name)
    {
        return PARAM + ":" + name;
    }

    public static String intensity(int slot)
    {
        return INTENSITY + ":" + slot;
    }

    public static String sourceNext(int row)
    {
        return SOURCE_NEXT + ":" + row;
    }

    public static String sourcePrevious(int row)
    {
        return SOURCE_PREVIOUS + ":" + row;
    }

    public static String recording(int index)
    {
        return RECORDING + ":" + index;
    }

    /**
     * The kind of target, e.g. "cell" for "cell:2:3".
     */
    public static String kind(String target)
    {
        int colon = target.indexOf(':');
        return colon < 0 ? target : target.substring(0, colon);
    }

    /**
     * The numbers after the kind, e.g. {2, 3} for "cell:2:3"; null when they're missing or not numbers.
     */
    public static int[] numbers(String target, int count)
    {
        String[] parts = argument(target).split(":");
        if (parts.length != count)
        {
            return null;
        }
        int[] numbers = new int[count];
        try
        {
            for (int i = 0; i < count; i++)
            {
                numbers[i] = Integer.parseInt(parts[i]);
            }
        }
        catch (NumberFormatException exception)
        {
            return null;
        }
        return numbers;
    }

    /**
     * Everything after the kind, e.g. "2:3" for "cell:2:3". Parameter names may contain colons themselves.
     */
    public static String argument(String target)
    {
        int colon = target.indexOf(':');
        return colon < 0 ? "" : target.substring(colon + 1);
    }

}
