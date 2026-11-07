package be.cmbsoft.livecontrol.fx;

/**
 * Hands out the parameters of one effect and registers them (e.g. for MIDI mapping). The prefix keeps the parameter
 * names of different effects apart, e.g. "Effect 1 frequency" and "Effect 2 frequency".
 */
public record EffectConfigurator(EffectConfiguratorContainer parent, String prefix)
{

    public Parameter newParameter(String name)
    {
        Parameter parameter = new Parameter(prefix + name);
        registerParameter(parameter);
        return parameter;
    }

    private void registerParameter(Parameter parameter)
    {
        parent.newParameter(parameter.getName(), parameter);
    }

}
