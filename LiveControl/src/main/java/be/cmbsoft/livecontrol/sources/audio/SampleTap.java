package be.cmbsoft.livecontrol.sources.audio;

import com.jsyn.Synthesizer;
import com.jsyn.ports.UnitInputPort;
import com.jsyn.ports.UnitOutputPort;
import com.jsyn.unitgen.UnitGenerator;
import processing.core.PApplet;
import processing.sound.Analyzer;

/**
 * Hands every sample of an audio input to another thread, with the time it came in: for analyses that need all of
 * them, like beat detection (the analysers of the Sound library only give the latest ones when asked). Connect it with
 * {@link #input(processing.sound.SoundObject)} like any analyser, then {@link #read(float[])} what came in since the
 * last read.
 * <p>
 * The samples go through a ring buffer of about 3 seconds: read at least that often, or the oldest ones are skipped.
 */
public class SampleTap extends Analyzer
{
    private static final int RING_SIZE = 1 << 17;

    private final Unit unit = new Unit();
    private       long readCount;

    public SampleTap(PApplet parent)
    {
        super(parent);
    }

    @Override
    protected void removeInput()
    {
        unit.input.disconnectAll();
        input = null;
    }

    @Override
    protected void setInput(UnitOutputPort port)
    {
        // The input is part of the library's synthesizer by now (the superclass added it)
        Synthesizer synthesizer = port.getUnitGenerator().getSynthesizer();
        if (unit.getSynthesizer() == null && synthesizer != null)
        {
            synthesizer.add(unit);
        }
        unit.input.connect(0, port, 0);
        unit.start();
    }

    /**
     * Copies the samples that came in since the last read, oldest first, up to the size of the buffer. Read again
     * while it returns a full buffer.
     *
     * @return how many were copied
     */
    public int read(float[] buffer)
    {
        long written = unit.written;
        if (written - readCount > RING_SIZE)
        {
            // Too long since the last read: skip what was overwritten
            readCount = written - RING_SIZE;
        }
        int count = (int) Math.min(buffer.length, written - readCount);
        for (int i = 0; i < count; i++)
        {
            buffer[i] = unit.ring[(int) ((readCount + i) & (RING_SIZE - 1))];
        }
        readCount += count;
        return count;
    }

    /**
     * The number of samples read so far.
     */
    public long getReadCount()
    {
        return readCount;
    }

    /**
     * When (in {@link System#nanoTime()}) the given sample came in, worked out from the last block that came in.
     */
    public long timeOf(long sample)
    {
        long written = unit.written;
        long time    = unit.writtenTime;
        int  rate    = getSampleRate();
        if (rate <= 0)
        {
            return time;
        }
        return time - Math.round((written - sample) * 1e9 / rate);
    }

    /**
     * The sample rate, 0 until there's an input.
     */
    public int getSampleRate()
    {
        return unit.getSynthesizer() == null ? 0 : unit.getSynthesizer().getFrameRate();
    }

    /**
     * Copies what comes in to the ring buffer, on the audio thread.
     */
    private static final class Unit extends UnitGenerator
    {
        private final    UnitInputPort input = new UnitInputPort("Input");
        private final    float[]       ring  = new float[RING_SIZE];
        private volatile long          written;
        private volatile long          writtenTime;

        Unit()
        {
            addPort(input);
        }

        @Override
        public void generate(int start, int limit)
        {
            double[] values = input.getValues();
            long     count  = written;
            for (int i = start; i < limit; i++)
            {
                ring[(int) (count & (RING_SIZE - 1))] = (float) values[i];
                count++;
            }
            writtenTime = System.nanoTime();
            written = count;
        }

    }

}
