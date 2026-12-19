package be.cmbsoft.midilive;

import be.cmbsoft.ilda.IldaRenderer;

abstract class Effect
{
    public abstract void noteOn(int channel, int pitch, int velocity);

    public abstract void noteOff(int channel, int pitch, int velocity);

    public abstract void controllerChange(int channel, int pitch, int velocity);

    abstract void display(IldaRenderer renderer);

    abstract void mouse();
}
