package be.cmbsoft.livecontrol;

import be.cmbsoft.ilda.IldaFrame;
import be.cmbsoft.livecontrol.settings.SourceSettings;
import be.cmbsoft.livecontrol.sources.Source;

import static be.cmbsoft.livecontrol.sources.EmptySource.EMPTY_FRAME;

public abstract class SourceWrapper
{
    Source source;

    protected SourceWrapper()
    {
    }

    public IldaFrame getFrame()
    {
        return source == null ? EMPTY_FRAME : source.getFrame();
    }

    public void next()
    {
        source = provideNextSource();
    }

    /**
     * For wrappers that know their first source when they're made, so it shows without calling {@link #next()}.
     */
    protected void setSource(Source source)
    {
        this.source = source;
    }

    public void mouseClicked()
    {

    }

    public abstract SourceSettings getSettings();

    protected abstract Source provideNextSource();

    public void previous()
    {
        source = providePreviousSource();
    }

    protected abstract Source providePreviousSource();

    public void edit()
    {
        editImpl();
    }

    /**
     * @return true if {@link #edit()} opens an editor for this source, so the UI can offer it.
     */
    public boolean isEditable() {
        return false;
    }

    protected abstract void editImpl();

}
