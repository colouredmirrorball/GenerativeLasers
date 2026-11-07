package be.cmbsoft.livecontrol.fx;

import java.util.Arrays;
import java.util.Optional;

import be.cmbsoft.livecontrol.ui.SelectionOption;

/**
 * The kinds of effect an effect column of the matrix can hold, as offered in the effect selection dialog.
 */
public enum EffectType implements SelectionOption
{
    STROBE("strobe", "Strobe", StrobeEffect.class),
    OSCILLABSTRACT("oscillabstract", "Oscillabstract", OscillabstractEffect.class),
    NONE("empty", "None", TrivialEffect.class);

    private final String                  icon;
    private final String                  label;
    private final Class<? extends Effect> effectClass;

    EffectType(String icon, String label, Class<? extends Effect> effectClass)
    {
        this.icon = icon;
        this.label = label;
        this.effectClass = effectClass;
    }

    public static Optional<EffectType> of(Effect effect)
    {
        return Arrays.stream(values()).filter(type -> type.effectClass.isInstance(effect)).findFirst();
    }

    /**
     * The type with the given name (as stored in the settings), or NONE for an unknown or missing name.
     */
    public static EffectType fromName(String name)
    {
        return Arrays.stream(values()).filter(type -> type.name().equals(name)).findFirst().orElse(NONE);
    }

    /**
     * Makes a fresh effect of this type. Its parameters are registered through the configurator. Not for
     * OSCILLABSTRACT, which needs a workspace: see LiveControl.createEffect().
     */
    public Effect create(EffectConfigurator configurator)
    {
        return switch (this)
        {
            case STROBE -> new StrobeEffect(configurator);
            case OSCILLABSTRACT -> throw new IllegalArgumentException(
                "An Oscillabstract effect needs a workspace, see LiveControl.createEffect()");
            case NONE -> new TrivialEffect();
        };
    }

    @Override
    public String getIcon()
    {
        return icon;
    }

    @Override
    public String getLabel()
    {
        return label;
    }
}
