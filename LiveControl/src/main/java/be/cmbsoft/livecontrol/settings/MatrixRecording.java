package be.cmbsoft.livecontrol.settings;

import java.util.ArrayList;
import java.util.List;

/**
 * A recorded sequence of matrix changes, without timing: one step per cell that was switched on or off.
 */
public class MatrixRecording
{
    private String     name;
    private List<Step> steps = new ArrayList<>();

    public MatrixRecording()
    {
        // For Jackson
    }

    public MatrixRecording(String name, List<Step> steps)
    {
        this.name = name;
        this.steps = new ArrayList<>(steps);
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public List<Step> getSteps()
    {
        return steps;
    }

    public void setSteps(List<Step> steps)
    {
        this.steps = steps == null ? new ArrayList<>() : steps;
    }

    /**
     * One cell of the matrix switching on or off.
     */
    public static class Step
    {
        private int     row;
        private int     column;
        private boolean enabled;

        public Step()
        {
            // For Jackson
        }

        public Step(int row, int column, boolean enabled)
        {
            this.row = row;
            this.column = column;
            this.enabled = enabled;
        }

        public int getRow()
        {
            return row;
        }

        public void setRow(int row)
        {
            this.row = row;
        }

        public int getColumn()
        {
            return column;
        }

        public void setColumn(int column)
        {
            this.column = column;
        }

        public boolean isEnabled()
        {
            return enabled;
        }

        public void setEnabled(boolean enabled)
        {
            this.enabled = enabled;
        }

    }

}
