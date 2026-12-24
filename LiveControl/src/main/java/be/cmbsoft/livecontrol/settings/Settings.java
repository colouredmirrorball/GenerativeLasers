package be.cmbsoft.livecontrol.settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import be.cmbsoft.ildaviewer.oscillabstract.Workspace;
import be.cmbsoft.ildaviewer.oscillabstract.blender.BlenderHost;
import be.cmbsoft.laseroutput.Bounds;
import be.cmbsoft.livecontrol.mapping.MappingSettings;
import be.cmbsoft.livecontrol.midi.MidiMapping;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;

public class Settings
{
    // The output in every matrix output slot, by OutputManager id; null for an empty slot. Null as a whole for
    // settings files from before slots existed: then the configured outputs fill the slots in order.
    private List<String> outputSlots;

    // targetLatency: briefly a setting, now the latency adjusts itself. Ignored so files that have it still load.
    @JsonIgnoreProperties({"targetLatency"})
    public static class EtherdreamOutputSettings extends OutputSettings
    {
        private String alias;
        private Bounds bounds;
        private float   intensity;
        public static final int DEFAULT_PPS = 30000;
        // Settings files from before this existed get the default
        private int pps = DEFAULT_PPS;

        public int getPps()
        {
            return pps;
        }

        public void setPps(int pps)
        {
            this.pps = pps;
        }

        public String getAlias()
        {
            return alias;
        }

        public void setAlias(String alias)
        {
            this.alias = alias;
        }

        public Bounds getBounds()
        {
            return bounds;
        }

        public void setBounds(Bounds bounds)
        {
            this.bounds = bounds;
        }

        public float getIntensity()
        {
            return intensity;
        }

        public void setIntensity(float intensity)
        {
            this.intensity = intensity;
        }

    }

    // Only in old settings: the ILDA files dropped on the Oscillabstract tab, in the order they were loaded, which old
    // Oscisources referred to by index. Read to convert those (see LiveControl.convertLegacyOscillabstractFiles()),
    // never written: Oscisources save their own files now.
    private List<String> oscillabstractFiles = new ArrayList<>();

    private final List<LsxOutputSettings>        lsxOutputs        = new ArrayList<>();
    private final List<EtherdreamOutputSettings> etherdreamOutputs = new ArrayList<>();
    // Legacy: control change (channel:controller) to parameter name, from before midiMappings. Read to convert it
    // (see MidiMapper.migrate()), never written.
    private final Map<ChannelAndNote, String>    midiMap           = new HashMap<>();
    // What the MIDI controls do. Null until read from the file or converted from the legacy midiMap. Read on the MIDI
    // threads while the draw thread changes it, hence the copy-on-write list.
    private       List<MidiMapping>              midiMappings;
    // The preset applied to a device, by MidiDevices.deviceKey(): its init messages are sent when the device's output
    // is opened, and mappings learned on it get its feedback values
    private       Map<String, String>            midiDevicePresets = new ConcurrentHashMap<>();

    public List<MidiMapping> getMidiMappings()
    {
        return midiMappings;
    }

    public void setMidiMappings(List<MidiMapping> midiMappings)
    {
        this.midiMappings = midiMappings == null ? null : new CopyOnWriteArrayList<>(midiMappings);
    }

    public Map<String, String> getMidiDevicePresets()
    {
        return midiDevicePresets;
    }

    public void setMidiDevicePresets(Map<String, String> midiDevicePresets)
    {
        this.midiDevicePresets = midiDevicePresets == null ? new ConcurrentHashMap<>()
            : new ConcurrentHashMap<>(midiDevicePresets);
    }

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public List<String> getOscillabstractFiles()
    {
        return oscillabstractFiles;
    }
    // The folder last picked for an ILDA folder source, so the folder chooser starts there next time
    private String lastIldaFolder;
    private       List<SourceSettings>           sources;
    // MIDI devices by name; null until read from the file or filled from the legacy fields below
    private       List<String>                   midiInputDevices;
    private       List<String>                   midiOutputDevices;
    // Legacy: one device per role, see getMidiInputDevices() and getMidiOutputDevices()
    private       String                         midiMatrixInputDevice;
    private       String                         midiMatrixOutputDevice;
    private       String                         midiControlDevice;
    private       String                         optimisationSettings;
    // The audio input device by name, as the Processing Sound library lists it; null for the system default
    private       String                         audioInputDevice;
    // The BPM panel and beat detection
    private BeatSettings beat = new BeatSettings();
    public static final int DEFAULT_OSC_INPUT_PORT = 9000;
    private             int oscInputPort           = DEFAULT_OSC_INPUT_PORT;
    // Frames from the LiveControl add-on for Blender
    private int blenderInputPort = BlenderHost.PORT;
    // Art-Net input: off by default, so LiveControl doesn't take the port from lighting software on this computer
    private boolean artNetEnabled;
    // The address of the network to listen on; null for all networks
    private String  artNetAddress;
    // Projection mapping: the scene, where the outputs are in it, dark zones and animation paths
    private MappingSettings mapping = new MappingSettings();
    // Matrix size; settings files from before these existed keep the defaults
    private int matrixRows    = 8;
    private int matrixEffects = 4;
    private int matrixOutputs = 4;

    public List<String> getOutputSlots()
    {
        return outputSlots;
    }

    public MappingSettings getMapping()
    {
        return mapping;
    }

    public void setMapping(MappingSettings mapping)
    {
        this.mapping = mapping == null ? new MappingSettings() : mapping;
    }
    // The effect in every effect column, by EffectType name
    private List<String> matrixEffectTypes = new ArrayList<>();

    public List<String> getMatrixEffectTypes()
    {
        return matrixEffectTypes;
    }

    public void setMatrixEffectTypes(List<String> matrixEffectTypes)
    {
        this.matrixEffectTypes = matrixEffectTypes == null ? new ArrayList<>() : matrixEffectTypes;
    }

    // The workspace of every effect column, null for columns that don't use one (only Oscillabstract effects do)
    private List<Workspace> matrixEffectWorkspaces = new ArrayList<>();

    public List<Workspace> getMatrixEffectWorkspaces()
    {
        return matrixEffectWorkspaces;
    }

    public void setMatrixEffectWorkspaces(List<Workspace> matrixEffectWorkspaces)
    {
        this.matrixEffectWorkspaces = matrixEffectWorkspaces == null ? new ArrayList<>() : matrixEffectWorkspaces;
    }

    // Recorded sequences of matrix states, see MatrixRecorder
    private List<MatrixRecording> matrixRecordings = new ArrayList<>();

    public List<MatrixRecording> getMatrixRecordings()
    {
        return matrixRecordings;
    }

    public void setMatrixRecordings(List<MatrixRecording> matrixRecordings)
    {
        this.matrixRecordings = matrixRecordings == null ? new ArrayList<>() : matrixRecordings;
    }

    public int getMatrixRows()
    {
        return matrixRows;
    }

    public void setMatrixRows(int matrixRows)
    {
        this.matrixRows = matrixRows;
    }

    public int getMatrixEffects()
    {
        return matrixEffects;
    }

    public void setMatrixEffects(int matrixEffects)
    {
        this.matrixEffects = matrixEffects;
    }

    public int getMatrixOutputs()
    {
        return matrixOutputs;
    }

    public void setMatrixOutputs(int matrixOutputs)
    {
        this.matrixOutputs = matrixOutputs;
    }

    public void setOutputSlots(List<String> outputSlots)
    {
        this.outputSlots = outputSlots;
    }

    public static class LsxOutputSettings extends OutputSettings
    {

        int timeline;
        int frameNumber;
        // Full power for settings files from before LSX outputs had an intensity
        private float intensity = 1f;

        public float getIntensity()
        {
            return intensity;
        }

        public void setIntensity(float intensity)
        {
            this.intensity = intensity;
        }

        public int getFrameNumber()
        {
            return frameNumber;
        }

        public void setFrameNumber(int frameNumber)
        {
            this.frameNumber = frameNumber;
        }

        public int getTimeline()
        {
            return timeline;
        }

        public void setTimeline(int timeline)
        {
            this.timeline = timeline;
        }

    }

    public List<SourceSettings> getSources()
    {
        return sources;
    }

    public void setSources(List<SourceSettings> sources)
    {
        this.sources = sources;
    }

    /**
     * The names of the MIDI devices to listen to. Every one of them drives the matrix (notes) and the controllers
     * (control changes). Settings files from before this existed get the old matrix input and control device.
     */
    public List<String> getMidiInputDevices()
    {
        if (midiInputDevices == null)
        {
            midiInputDevices = new ArrayList<>();
            addLegacyDevice(midiInputDevices, midiMatrixInputDevice);
            addLegacyDevice(midiInputDevices, midiControlDevice);
        }
        return midiInputDevices;
    }

    public void setMidiInputDevices(List<String> midiInputDevices)
    {
        this.midiInputDevices = midiInputDevices == null ? null : new ArrayList<>(midiInputDevices);
    }

    private static void addLegacyDevice(List<String> devices, String device)
    {
        if (device != null && !devices.contains(device))
        {
            devices.add(device);
        }
    }

    /**
     * The names of the MIDI devices the matrix state is sent to (the Launchpad lights). Settings files from before
     * this existed get the old matrix output device.
     */
    public List<String> getMidiOutputDevices()
    {
        if (midiOutputDevices == null)
        {
            midiOutputDevices = new ArrayList<>();
            addLegacyDevice(midiOutputDevices, midiMatrixOutputDevice);
        }
        return midiOutputDevices;
    }

    public void setMidiOutputDevices(List<String> midiOutputDevices)
    {
        this.midiOutputDevices = midiOutputDevices == null ? null : new ArrayList<>(midiOutputDevices);
    }

    /**
     * The UDP port the whole program listens on for OSC (Oscillabstract's External signal elements and scripts), 0 to
     * not listen. Settings files from before this existed get the default.
     */
    public int getOscInputPort()
    {
        return oscInputPort;
    }

    public void setOscInputPort(int oscInputPort)
    {
        this.oscInputPort = Math.clamp(oscInputPort, 0, 65535);
    }

    /**
     * The UDP port the whole program listens on for frames from Blender (Oscillabstract's Blender elements), 0 to not
     * listen. Settings files from before this existed get the default.
     */
    public int getBlenderInputPort()
    {
        return blenderInputPort;
    }

    public void setBlenderInputPort(int blenderInputPort)
    {
        this.blenderInputPort = Math.clamp(blenderInputPort, 0, 65535);
    }

    /**
     * Whether the whole program listens for Art-Net (for Oscillabstract's External signal elements).
     */
    public boolean isArtNetEnabled()
    {
        return artNetEnabled;
    }

    public void setArtNetEnabled(boolean artNetEnabled)
    {
        this.artNetEnabled = artNetEnabled;
    }

    /**
     * The address of this computer on the network to listen on for Art-Net (e.g. 2.0.0.10), null for all networks.
     */
    public String getArtNetAddress()
    {
        return artNetAddress;
    }

    public void setArtNetAddress(String artNetAddress)
    {
        this.artNetAddress = artNetAddress == null || artNetAddress.isBlank() ? null : artNetAddress.strip();
    }

    public String getAudioInputDevice()
    {
        return audioInputDevice;
    }

    public BeatSettings getBeat()
    {
        return beat;
    }

    public void setBeat(BeatSettings beat)
    {
        this.beat = beat == null ? new BeatSettings() : beat;
    }

    public void setAudioInputDevice(String audioInputDevice)
    {
        this.audioInputDevice = audioInputDevice;
    }

    // Only in old settings, read to fill the device lists above and never written: setters without getters

    public void setMidiMatrixInputDevice(String midiMatrixInputDevice)
    {
        this.midiMatrixInputDevice = midiMatrixInputDevice;
    }

    public void setMidiMatrixOutputDevice(String midiMatrixOutputDevice)
    {
        this.midiMatrixOutputDevice = midiMatrixOutputDevice;
    }

    public void setMidiControlDevice(String midiControlDevice)
    {
        this.midiControlDevice = midiControlDevice;
    }

    public String getOptimisationSettings()
    {
        return optimisationSettings;
    }

    public void setOptimisationSettings(String optimisationSettings)
    {
        this.optimisationSettings = optimisationSettings;
    }

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public Map<ChannelAndNote, String> getMidiMap()
    {
        return midiMap;
    }

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public void setMidiMap(Map<ChannelAndNote, String> midiMap)
    {
        this.midiMap.clear();
        if (midiMap != null)
        {
            this.midiMap.putAll(midiMap);
        }
    }

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    public void setOscillabstractFiles(List<String> oscillabstractFiles)
    {
        this.oscillabstractFiles = oscillabstractFiles == null ? new ArrayList<>() : new ArrayList<>(
            oscillabstractFiles);
    }

    @JsonSubTypes({@JsonSubTypes.Type(value = EtherdreamOutputSettings.class, name = "Etherdream"),
        @JsonSubTypes.Type(value = LsxOutputSettings.class, name = "LSX")})
    public static class OutputSettings
    {
        String host;
        int    port;
        private boolean invertX;
        private boolean invertY;
        // On for settings files from before this option existed
        private boolean blankStaticDots = true;
        // Image fills the bounds for settings files from before these existed
        private float offsetX = 0;
        private float offsetY = 0;
        private float sizeX   = 1;
        private float sizeY   = 1;
        // Whether the size faders move together in the output configuration panel
        private boolean sizesLinked;
        // The output's OptimisationSettings, as written by OptimisationSettings.toJSON(). Null for settings files
        // from before outputs had their own: they get LaserOutputWrapper.defaultOptimisationSettings().
        private String optimisation;

        public String getOptimisation()
        {
            return optimisation;
        }

        public void setOptimisation(String optimisation)
        {
            this.optimisation = optimisation;
        }

        public boolean isSizesLinked()
        {
            return sizesLinked;
        }

        public void setSizesLinked(boolean sizesLinked)
        {
            this.sizesLinked = sizesLinked;
        }

        public float getOffsetX()
        {
            return offsetX;
        }

        public void setOffsetX(float offsetX)
        {
            this.offsetX = offsetX;
        }

        public float getOffsetY()
        {
            return offsetY;
        }

        public void setOffsetY(float offsetY)
        {
            this.offsetY = offsetY;
        }

        public float getSizeX()
        {
            return sizeX;
        }

        public void setSizeX(float sizeX)
        {
            this.sizeX = sizeX;
        }

        public float getSizeY()
        {
            return sizeY;
        }

        public void setSizeY(float sizeY)
        {
            this.sizeY = sizeY;
        }

        public boolean isBlankStaticDots()
        {
            return blankStaticDots;
        }

        public void setBlankStaticDots(boolean blankStaticDots)
        {
            this.blankStaticDots = blankStaticDots;
        }

        public boolean isInvertX()
        {
            return invertX;
        }

        public void setInvertX(boolean invertX)
        {
            this.invertX = invertX;
        }

        public boolean isInvertY()
        {
            return invertY;
        }

        public void setInvertY(boolean invertY)
        {
            this.invertY = invertY;
        }

        public String getHost()
        {
            return host;
        }

        public void setHost(String host)
        {
            this.host = host;
        }

        public int getPort()
        {
            return port;
        }

        public void setPort(int port)
        {
            this.port = port;
        }

    }

    public String getLastIldaFolder()
    {
        return lastIldaFolder;
    }

    public void setLastIldaFolder(String lastIldaFolder)
    {
        this.lastIldaFolder = lastIldaFolder;
    }

    public List<LsxOutputSettings> getLsxOutputs()
    {
        return lsxOutputs;
    }

    public List<EtherdreamOutputSettings> getEtherdreamOutputs()
    {
        return etherdreamOutputs;
    }
}
