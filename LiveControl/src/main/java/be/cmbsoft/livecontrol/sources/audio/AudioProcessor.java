package be.cmbsoft.livecontrol.sources.audio;

import java.util.HashSet;
import java.util.Set;

import com.jsyn.devices.AudioDeviceManager;
import processing.core.PApplet;
import processing.sound.Amplitude;
import processing.sound.AudioIn;
import processing.sound.FFT;
import processing.sound.Sound;
import processing.sound.Waveform;

import static be.cmbsoft.livecontrol.LiveControl.error;
import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * Listens to an audio input device and analyses it (amplitude per channel, waveform and spectrum of the left one) for
 * the audio sources. The device is picked by name, as the Processing Sound library lists it; null is the system
 * default.
 * <p>
 * The library (JSyn, through Java Sound) never lets go of an input it opened: opening a device a second time in the
 * same run fails, and leaves the audio dead until a restart. The default device is opened as soon as the library
 * starts. So {@link #setInputDevice(String)} only switches to devices that weren't used yet; for the others it keeps
 * the current one and LiveControl has to be restarted, see {@link #isRestartNeeded(String)}.
 */
public class AudioProcessor
{

    private final PApplet      parent;
    private final Waveform  waveform;
    private final FFT       fft;
    private final Amplitude amplitudeLeft;
    private final Amplitude amplitudeRight;
    // Every sample of the left input, for the beat detection
    private final SampleTap sampleTap;
    private final int       samples = 200;
    private final int       bands   = 256;
    // Devices opened in this run, by id: they can't be opened again
    private final Set<Integer> usedDevices = new HashSet<>();
    private       AudioIn      inputLeft;
    private       AudioIn      inputRight;
    // The device listened to, by id
    private       int          activeDevice;

    /**
     * @param inputDevice the device to listen to, null for the system default. When it isn't there, the default is
     *                    used.
     */
    public AudioProcessor(PApplet parent, String inputDevice)
    {
        this.parent = parent;
        // Starting the library opens the default input
        activeDevice = defaultDevice();
        usedDevices.add(activeDevice);
        int device = deviceId(inputDevice);
        if (device < 0)
        {
            log("Audio input " + inputDevice + " is not available, using the default input");
        }
        else if (device != activeDevice)
        {
            selectDevice(device);
        }
        log("Audio input: " + deviceName(activeDevice));

        inputLeft = new AudioIn(parent, 0);
        inputLeft.start();
        inputRight = new AudioIn(parent, 1);
        inputRight.start();

        amplitudeRight = new Amplitude(parent);
        amplitudeLeft = new Amplitude(parent);
        waveform = new Waveform(parent, samples);
        fft = new FFT(parent, bands);
        sampleTap = new SampleTap(parent);
        connectAnalysers();
    }

    private static int defaultDevice()
    {
        return Sound.getAudioDeviceManager().getDefaultInputDeviceID();
    }

    /**
     * The id of an input device by name, the default one for null, or -1 when there's no such input.
     */
    private static int deviceId(String name)
    {
        if (name == null)
        {
            return defaultDevice();
        }
        try
        {
            AudioDeviceManager manager = Sound.getAudioDeviceManager();
            for (int id = 0; id < manager.getDeviceCount(); id++)
            {
                if (name.equals(manager.getDeviceName(id)) && manager.getMaxInputChannels(id) > 0)
                {
                    return id;
                }
            }
        }
        catch (RuntimeException exception)
        {
            error("Could not list the audio devices", exception);
        }
        return -1;
    }

    private void selectDevice(int device)
    {
        usedDevices.add(device);
        try
        {
            Sound.inputDevice(device);
            activeDevice = device;
        }
        catch (RuntimeException exception)
        {
            error("Could not switch to audio input " + deviceName(device), exception);
        }
    }

    private static String deviceName(int device)
    {
        return Sound.getAudioDeviceManager().getDeviceName(device);
    }

    private void connectAnalysers()
    {
        amplitudeRight.input(inputRight);
        amplitudeLeft.input(inputLeft);
        waveform.input(inputLeft);
        fft.input(inputLeft);
        sampleTap.input(inputLeft);
    }

    /**
     * Listens to another device from now on, if the library allows it (see the class comment).
     *
     * @param inputDevice the device, null for the system default
     * @return false when it couldn't switch: the device isn't there, or was already used in this run (then
     * {@link #isRestartNeeded(String)} is true). The current device stays in use then.
     */
    public boolean setInputDevice(String inputDevice)
    {
        int device = deviceId(inputDevice);
        if (device == activeDevice)
        {
            return true;
        }
        if (device < 0)
        {
            log("Audio input " + inputDevice + " is not available");
            return false;
        }
        if (usedDevices.contains(device))
        {
            log("Audio input " + deviceName(device) + " was already used: restart LiveControl to switch to it");
            return false;
        }
        // The inputs have to go before switching, and new ones made after: the old ones stay silent
        inputLeft.stop();
        inputRight.stop();
        selectDevice(device);
        inputLeft = new AudioIn(parent, 0);
        inputLeft.start();
        inputRight = new AudioIn(parent, 1);
        inputRight.start();
        connectAnalysers();
        log("Audio input: " + deviceName(activeDevice));
        return true;
    }

    /**
     * True when the given device (null for the system default) is there but can only be used after restarting.
     */
    public boolean isRestartNeeded(String inputDevice)
    {
        int device = deviceId(inputDevice);
        return device >= 0 && device != activeDevice && usedDevices.contains(device);
    }

    public Amplitude getAmplitudeLeft()
    {
        return amplitudeLeft;
    }

    public Amplitude getAmplitudeRight()
    {
        return amplitudeRight;
    }

    public FFT getFft()
    {
        return fft;
    }

    public AudioIn getInputLeft()
    {
        return inputLeft;
    }

    public AudioIn getInputRight()
    {
        return inputRight;
    }

    /**
     * Every sample of the (left) input, for the beat detection.
     */
    public SampleTap getSampleTap()
    {
        return sampleTap;
    }

    public Waveform getWaveform()
    {
        return waveform;
    }

    public float[] getAnalysedFftSpectrum()
    {
        fft.analyze();
        return fft.spectrum;
    }

    public int getSamplesAmount()
    {
        return samples;
    }

}
