package be.cmbsoft.midilive;

import java.util.Arrays;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Transmitter;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.ilda.IldaRenderer;
import be.cmbsoft.laseroutput.LsxOscOutput;
import org.jetbrains.annotations.NotNull;
import processing.core.PApplet;
import processing.core.PVector;

public class MidiLive extends PApplet implements Receiver
{

    class BeamEffect extends Effect
    {


        int       amount       = 10;
        float     speed        = 0.1f;
        PVector[] positions    = new PVector[amount];
        PVector[] oldPositions = new PVector[amount];
        float[]   sizes        = new float[amount];
        int[]     colors       = new int[amount];
        int[]     oldColors    = new int[amount];
        int       currentIndex = 0;

        public BeamEffect()
        {
            assignRandomPositions();
            assignRandomColors();
            System.arraycopy(positions, 0, oldPositions, 0, positions.length);
            for (int i = 0; i < sizes.length; i++)
            {
                sizes[i] = 10;
            }
            Arrays.fill(colors, firstColor);
            System.arraycopy(colors, 0, oldColors, 0, oldColors.length);
        }

        @Override
        public void noteOn(int channel, int pitch, int velocity)
        {
            println(pitch, velocity);
            if (velocity == 0)
            {
                return;
            }
            if (velocity >= 100)
            {
                assignRandomColors();
            }
            positions[currentIndex] = randomPVector();
            sizes[currentIndex]     = map(velocity, 0, 127, 10, 250);

            colorMode(RGB);
            // Map pitch to note
            int n = pitch % 12;
            int nextColor = switch (n)
            {
                case 0 -> color(firstColor);
                case 1 -> color(255, 0, 0);
                case 2 -> color(255, 127, 0);
                case 3 -> color(255, 255, 0);
                case 4 -> color(127, 255, 0);
                case 5 -> color(0, 255, 0);
                case 6 -> color(0, 255, 127);
                case 7 -> color(0, 255, 255);
                case 8 -> color(0, 127, 255);
                case 9 -> color(0, 0, 255);
                case 10 -> color(127, 0, 255);
                case 11 -> color(255, 0, 255);
                default -> firstColor;
            };
            colors[currentIndex] = nextColor;

            currentIndex++;
            if (currentIndex >= positions.length)
            {
                currentIndex = 0;
            }
        }

        @Override
        public void noteOff(int channel, int pitch, int velocity)
        {

        }

        @Override
        public void controllerChange(int channel, int pitch, int velocity)
        {
            if (channel == 1)
            {
                speed = map(pitch, 0, 127, 0.01f, 0.5f);
            } else if (channel == 2)
            {
                amount       = (int) map(pitch, 0, 127, 1, 100);
                positions    = new PVector[amount];
                oldPositions = new PVector[amount];
                assignRandomPositions();
            }
        }

        private @NotNull PVector randomPVector()
        {
            return new PVector((int) random(width), (int) random(height));
        }

        @Override
        void display(IldaRenderer renderer)
        {
            for (int i = 0; i < positions.length; i++)
            {
                renderer.stroke(red(oldColors[i]), green(oldColors[i]), blue(oldColors[i]));
                float x = oldPositions[i].x;
                float y = oldPositions[i].y;
                //renderer.point(x, y);
                renderer.ellipse(x, y, sizes[i], sizes[i]);
                //renderer.ellipse(x, y, sizes[i]*2, sizes[i]*2);
                // slowly move the size back to 10
                sizes[i] = lerp(sizes[i], 10, 0.025f);
                // slowly move the color back to the first color
                oldColors[i]      = lerpColor(oldColors[i], colors[i], 0.025f);
                oldPositions[i].x = x + (positions[i].x - x) * speed;
                oldPositions[i].y = y + (positions[i].y - y) * speed;
            }
        }

        @Override
        void mouse()
        {
            if (mouseButton == RIGHT)
            {
                assignRandomPositions();
            }
        }

        void assignRandomPositions()
        {
            for (int i = 0; i < positions.length; i++)
            {
                positions[i] = randomPVector();
            }
        }

    }
    public int   firstColor;
    public int   secondColor;
    public int   newFirstColor;
    public int   newSecondColor;
    public float colorSpeed      = 0.075f;
    public int   effectIndex     = 0;
    public int   amountOfEffects = 1;
    IldaRenderer r;
    LsxOscOutput output;
    Effect       currentEffect;
    boolean showPointCount = false;

    public static void error(Exception e)
    {
        e.printStackTrace();
    }

    public static void error(String s, Exception exception)
    {
        System.err.println(s);
        exception.printStackTrace();
    }

    public static void error(String message)
    {
        System.err.println(message);
    }

    public static void log(String message)
    {
        System.out.println(message);
    }

    public static void main(String[] passedArgs)
    {
        String[] appletArgs = new String[]{MidiLive.class.getPackageName()};
        MidiLive midiLive   = new MidiLive();
        PApplet.runSketch(appletArgs, midiLive);
    }

    @Override
    public void settings()
    {
        size(800, 800, P3D);
    }

    @Override
    public void setup()
    {
        background(0);
        fill(255);
        textSize(32);
        r = new IldaRenderer(this);

        r.setOverwrite(true);
        r.setEllipseDetail(0.5f);
        r.setEllipseCorrection(0);
        r.setOptimise(false);

        // The LSX OSC output sends frames over OSC to LSX.
        output = new LsxOscOutput(1, // Timeline (projector number)
            10, // Frame catalog index
            "127.0.0.1", // IP address of computer running LSX
            10000
            // Port of the LSX OSC server. This can be changed using Setup >> Remote Control >> OSC Setup >> Listening port.
        );

        // Use the arrow keys to switch between effects.
        currentEffect = new BeamEffect();
        colorMode(HSB);
        assignRandomColors();

        setupMidi();


//        midi = new MidiBus(this);
//        midi.addInput("Rubix24");
//        midi.addMidiListener(this);


    }

    public void setupMidi()
    {
        MidiDevice.Info[] midiDeviceInfo = MidiSystem.getMidiDeviceInfo();
        MidiDevice.Info   device         = null;
        log("Looking for MIDI devices...");
        for (MidiDevice.Info info : midiDeviceInfo)
        {
            log("[" + info.getName() + "] " + info + ": " + info.getDescription() + " (" + info.getVendor() + " "
                + info.getVersion() + ")");
            if (info.getName().contains("Rubix24"))
            {
                device = info;
            }
        }
        if (device != null)
        {
            addInput(device);
        }


    }

    @Override
    public void draw()
    {
        background(0);

        lerpColors();

        r.beginDraw();
        r.background();

        currentEffect.display(r);
        r.endDraw();
        IldaFrame currentFrame = r.getCurrentFrame();
        currentFrame.renderFrame(this);

        if (showPointCount)
        {
            int pointCount = currentFrame.getPointCount();
            fill(255);
            text(pointCount, 20, 20);
        }

        output.project(currentFrame);
    }

    public void noteOn(int channel, int pitch, int velocity)
    {
        currentEffect.noteOn(channel, pitch, velocity);
    }

    public void noteOff(int channel, int pitch, int velocity)
    {
        currentEffect.noteOff(channel, pitch, velocity);
    }

    public void controllerChange(int channel, int pitch, int velocity)
    {
        currentEffect.controllerChange(channel, pitch, velocity);
    }

    @Override
    public void send(MidiMessage message, long timeStamp)
    {
        if (message instanceof ShortMessage shortMessage)
        {
            int command = shortMessage.getCommand();
            int channel = shortMessage.getChannel();
            int data1   = shortMessage.getData1();
            int data2   = shortMessage.getData2();


            // Note On event
            if (command == ShortMessage.NOTE_ON)
            {
                //logMidi("Note On - Channel: " + channel + ", Note: " + data1 + ", Velocity: " + data2);
                noteOn(channel, data1, data2);
            }
            // Note Off event
            else if (command == ShortMessage.NOTE_OFF)
            {
                //logMidi("Note Off - Channel: " + channel + ", Note: " + data1 + ", Velocity: " + data2);
                noteOff(channel, data1, data2);
            }
            // Control Change event
            else if (command == ShortMessage.CONTROL_CHANGE)
            {
                //logMidi("Control Change - Channel: " + channel + ", Controller: " + data1 + ", Value: " + data2);
                //controlChange(channel, data1, data2);
            }
        }
    }

    @Override
    public void close()
    {

    }

    public void mousePressed()
    {
        if (mouseButton == LEFT)
        {
            assignRandomColors();
        }
        currentEffect.mouse();
    }

    public void keyPressed()
    {
        if (key == CODED)
        {
            if (keyCode == LEFT)
            {
                previousEffect();
            } else if (keyCode == RIGHT)
            {
                nextEffect();
            }
        }
        if (key == 'P' || key == 'p')
        {
            showPointCount = !showPointCount;
        }
    }

    public void exit()
    {
        // For safety, disable laser output when exiting
        output.sendEmptyFrame();
        super.exit();
    }

    private MidiDevice addInput(MidiDevice.Info info)
    {
        MidiDevice device = null;
        try
        {
            if (info != null)
            {
                device = MidiSystem.getMidiDevice(info);


                Transmitter transmitter = device.getTransmitter();
                transmitter.setReceiver(this);

                device.open();

            }


        } catch (Exception exception)
        {
            // Continue without MIDI
            error("Could not open device ", exception);
        }
        return device;
    }

    void assignRandomColors()
    {
        newFirstColor  = randomColor();
        newSecondColor = randomColor();
    }

    void lerpColors()
    {
        // Fade nicely between the new color and the old one
        firstColor  = lerpColor(firstColor, newFirstColor, colorSpeed);
        secondColor = lerpColor(secondColor, newSecondColor, colorSpeed);
    }

    int randomColor()
    {
        // Use Gaussian distribution to favor saturated colours
        return color((int) random(255), 255 - 255 * randomGaussian(), 255);
    }

    void nextEffect()
    {
        setEffect(++effectIndex >= amountOfEffects ? effectIndex = 0 : effectIndex);
    }

    void previousEffect()
    {
        setEffect(--effectIndex < 0 ? effectIndex = amountOfEffects - 1 : effectIndex);
    }

    void setEffect(int index)
    {
        switch (index)
        {
            case 0:
            default:
                currentEffect = new BeamEffect();
                break;
//            case 1 :
//                currentEffect = new ConeEffect();
//                break;
//            case 2:
//                currentEffect = new SineEffect();
//                break;
//            case 3:
//                currentEffect = new LineEffect();
//                break;
        }
    }
}
