package be.cmbsoft.livecontrol.ui;

import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.File;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * P5's file dialog is wonky (it does not auto focus and it minimises the current frame).
 */
public final class FileChooser
{
    private static boolean lookAndFeelSet;

    private FileChooser()
    {
    }

    public static void open(String title, String description, String extension, File initial,
        Consumer<File> onChosen)
    {
        show(title, description, extension, initial, false, onChosen);
    }

    private static void show(String title, String description, String extension, File initial, boolean save,
        Consumer<File> onChosen)
    {
        SwingUtilities.invokeLater(() ->
        {
            setSystemLookAndFeel();
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(title);
            chooser.setFileFilter(new FileNameExtensionFilter(description + " (*." + extension + ")", extension));
            if (initial != null)
            {
                if (save)
                {
                    chooser.setSelectedFile(initial);
                }
                else
                {
                    chooser.setCurrentDirectory(initial.isDirectory() ? initial : initial.getParentFile());
                }
            }
            withOwner(owner -> choose(chooser, owner, extension, save), onChosen);
        });
    }

    private static void setSystemLookAndFeel()
    {
        if (lookAndFeelSet)
        {
            return;
        }
        lookAndFeelSet = true;
        try
        {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        }
        catch (Exception e)
        {
            log("Could not use the system look for file dialogs: " + e.getMessage());
        }
    }

    private static void withOwner(Function<JFrame, File> dialog, Consumer<File> onChosen)
    {
        JFrame owner = new JFrame();
        owner.setUndecorated(true);
        owner.setAlwaysOnTop(true);
        owner.setLocationRelativeTo(null);
        owner.setVisible(true);
        try
        {
            File chosen = dialog.apply(owner);
            if (chosen != null)
            {
                onChosen.accept(chosen);
            }
        }
        finally
        {
            owner.dispose();
        }
    }

    private static File choose(JFileChooser chooser, JFrame owner, String extension, boolean save)
    {
        while (true)
        {
            int result = save ? chooser.showSaveDialog(owner) : chooser.showOpenDialog(owner);
            if (result != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null)
            {
                return null; // Cancelled
            }
            File file = chooser.getSelectedFile();
            if (!save)
            {
                return file;
            }
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith("." + extension))
            {
                file = new File(file.getParentFile(), file.getName() + "." + extension);
            }
            if (!file.exists() || JOptionPane.showConfirmDialog(owner, file.getName() + " already exists. Replace it?",
                "Replace file", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION)
            {
                return file;
            }
            chooser.setSelectedFile(file); // Pick another name
        }
    }

    /**
     * Like {@link #open(String, String, String, File, Consumer)}, for a file with any of several extensions (e.g. the
     * image formats).
     */
    public static void openAny(String title, String description, String[] extensions, File initial,
        Consumer<File> onChosen)
    {
        SwingUtilities.invokeLater(() ->
        {
            setSystemLookAndFeel();
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(title);
            chooser.setFileFilter(new FileNameExtensionFilter(description, extensions));
            if (initial != null)
            {
                chooser.setCurrentDirectory(initial.isDirectory() ? initial : initial.getParentFile());
            }
            withOwner(owner -> choose(chooser, owner, extensions[0], false), onChosen);
        });
    }

    public static void save(String title, String description, String extension, File initial,
        Consumer<File> onChosen)
    {
        show(title, description, extension, initial, true, onChosen);
    }

    public static void openFolder(String title, File initial, Consumer<File> onChosen)
    {
        SwingUtilities.invokeLater(() ->
        {
            setSystemLookAndFeel();
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle(title);
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setAcceptAllFileFilterUsed(false);
            if (initial != null)
            {
                chooser.setSelectedFile(initial); // Also makes its parent the current folder
            }
            withOwner(owner ->
                    chooser.showDialog(owner, "Select") == JFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() :
                        null,
                onChosen);
        });
    }

}
