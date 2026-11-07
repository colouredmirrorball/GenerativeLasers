package be.cmbsoft.livecontrol.ui;

/**
 * Something that can be picked in a {@link SelectionDialog}: shown as an icon with a label underneath.
 */
public interface SelectionOption
{

    /**
     * Name of the icon in data/icons, without the .svg extension.
     */
    String getIcon();

    String getLabel();

}
