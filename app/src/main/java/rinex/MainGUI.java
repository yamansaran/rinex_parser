package rinex;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * Swing GUI for the RINEX position solver.
 * - Browse for one .26o observation file
 * - Browse for one or more .rnx navigation files
 * - Settings panel for optional correction models
 * - Process and save .pos output
 */
public class MainGUI extends JFrame {

    private JTextField obsFileField;
    private DefaultListModel<String> navListModel;
    private JList<String> navFileList;
    private JTextArea logArea;
    private JButton processButton;
    private JFileChooser fileChooser;

    // Settings checkboxes
    private JCheckBox chkSagnac;
    private JCheckBox chkTropo;
    private JCheckBox chkKlobuchar;
    private JCheckBox chkIonoFree;
    private JCheckBox chkElevWeighting;

    private List<File> navFiles = new ArrayList<>();
    private File obsFile = null;

    public MainGUI() {
        super("RINEX GNSS Position Solver");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(750, 620);
        setMinimumSize(new Dimension(600, 500));
        setLocationRelativeTo(null);

        // Set window icon
        java.net.URL iconURL = getClass().getResource("/psiaki_hip.png");
        if (iconURL != null) {
            setIconImage(new javax.swing.ImageIcon(iconURL).getImage());
        }

        fileChooser = new JFileChooser();
        fileChooser.setCurrentDirectory(new File(System.getProperty("user.home")));

        buildUI();
    }

    private void buildUI() {
        JPanel mainPanel = new JPanel(new BorderLayout(8, 8));
        mainPanel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // --- Top: file selection panel ---
        JPanel filePanel = new JPanel(new GridBagLayout());
        filePanel.setBorder(BorderFactory.createTitledBorder("Input Files"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Observation file row
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0;
        filePanel.add(new JLabel("Observation (.26o):"), gbc);

        obsFileField = new JTextField();
        obsFileField.setEditable(false);
        gbc.gridx = 1; gbc.weightx = 1.0;
        filePanel.add(obsFileField, gbc);

        JButton browseObs = new JButton("Browse...");
        gbc.gridx = 2; gbc.weightx = 0;
        filePanel.add(browseObs, gbc);

        // Navigation files row
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        filePanel.add(new JLabel("Navigation (.rnx):"), gbc);

        navListModel = new DefaultListModel<>();
        navFileList = new JList<>(navListModel);
        navFileList.setVisibleRowCount(3);
        JScrollPane navScroll = new JScrollPane(navFileList);
        navScroll.setPreferredSize(new Dimension(300, 72));
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.BOTH;
        filePanel.add(navScroll, gbc);

        JPanel navButtons = new JPanel(new GridLayout(2, 1, 0, 4));
        JButton browseNav = new JButton("Add...");
        JButton removeNav = new JButton("Remove");
        navButtons.add(browseNav);
        navButtons.add(removeNav);
        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.HORIZONTAL;
        filePanel.add(navButtons, gbc);

        // --- Settings panel ---
        JPanel settingsPanel = new JPanel();
        settingsPanel.setBorder(BorderFactory.createTitledBorder("Corrections (off = clock only)"));
        settingsPanel.setLayout(new BoxLayout(settingsPanel, BoxLayout.Y_AXIS));

        chkSagnac = new JCheckBox("Earth rotation (Sagnac effect)");
        chkTropo = new JCheckBox("Troposphere (Saastamoinen)");
        chkKlobuchar = new JCheckBox("Ionosphere (Klobuchar, single-freq)");
        chkIonoFree = new JCheckBox("Iono-free dual-freq combination (L1/L5)");
        chkElevWeighting = new JCheckBox("Elevation-dependent weighting");

        settingsPanel.add(chkSagnac);
        settingsPanel.add(chkTropo);
        settingsPanel.add(chkKlobuchar);
        settingsPanel.add(chkIonoFree);
        settingsPanel.add(chkElevWeighting);

        // Combine file panel + settings panel in top area
        JPanel topPanel = new JPanel(new BorderLayout(8, 8));
        topPanel.add(filePanel, BorderLayout.CENTER);
        topPanel.add(settingsPanel, BorderLayout.SOUTH);
        mainPanel.add(topPanel, BorderLayout.NORTH);

        // --- Center: log area ---
        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Log"));
        mainPanel.add(logScroll, BorderLayout.CENTER);

        // --- Bottom: process button ---
        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        processButton = new JButton("Process & Save Position File");
        processButton.setEnabled(false);
        processButton.setFont(processButton.getFont().deriveFont(Font.BOLD));
        bottomPanel.add(processButton);
        mainPanel.add(bottomPanel, BorderLayout.SOUTH);

        setContentPane(mainPanel);

        // --- Event handlers ---
        browseObs.addActionListener(e -> browseObsFile());
        browseNav.addActionListener(e -> browseNavFiles());
        removeNav.addActionListener(e -> removeSelectedNav());
        processButton.addActionListener(e -> runProcessing());
    }

    private SolverSettings buildSettings() {
        SolverSettings s = new SolverSettings();
        s.enableSagnac = chkSagnac.isSelected();
        s.enableTropo = chkTropo.isSelected();
        s.enableKlobuchar = chkKlobuchar.isSelected();
        s.enableIonoFree = chkIonoFree.isSelected();
        s.enableElevWeighting = chkElevWeighting.isSelected();
        return s;
    }

    private void browseObsFile() {
        fileChooser.setMultiSelectionEnabled(false);
        fileChooser.resetChoosableFileFilters();
        fileChooser.setFileFilter(new FileNameExtensionFilter(
            "RINEX Observation Files (*.26o, *.obs)", "26o", "obs"));

        if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            obsFile = fileChooser.getSelectedFile();
            obsFileField.setText(obsFile.getAbsolutePath());
            updateProcessButton();
        }
    }

    private void browseNavFiles() {
        fileChooser.setMultiSelectionEnabled(true);
        fileChooser.resetChoosableFileFilters();
        fileChooser.setFileFilter(new FileNameExtensionFilter(
            "RINEX Navigation Files (*.rnx, *.nav)", "rnx", "nav"));

        if (fileChooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            for (File f : fileChooser.getSelectedFiles()) {
                if (!navFiles.contains(f)) {
                    navFiles.add(f);
                    navListModel.addElement(f.getName());
                }
            }
            updateProcessButton();
        }
    }

    private void removeSelectedNav() {
        int idx = navFileList.getSelectedIndex();
        if (idx >= 0) {
            navFiles.remove(idx);
            navListModel.remove(idx);
            updateProcessButton();
        }
    }

    private void updateProcessButton() {
        processButton.setEnabled(obsFile != null && !navFiles.isEmpty());
    }

    private void runProcessing() {
        processButton.setEnabled(false);
        logArea.setText("");

        SolverSettings settings = buildSettings();

        PrintStream logStream = new PrintStream(new OutputStream() {
            StringBuilder buf = new StringBuilder();
            @Override
            public void write(int b) {
                if (b == '\n') {
                    String line = buf.toString();
                    buf.setLength(0);
                    SwingUtilities.invokeLater(() -> {
                        logArea.append(line + "\n");
                        logArea.setCaretPosition(logArea.getDocument().getLength());
                    });
                } else {
                    buf.append((char) b);
                }
            }
        });

        PrintStream origOut = System.out;
        PrintStream origErr = System.err;
        System.setOut(logStream);
        System.setErr(logStream);

        new Thread(() -> {
            try {
                log("Parsing observation file: " + obsFile.getName());
                RinexObsParser obsParser = new RinexObsParser();
                List<ObservationEpoch> epochs = obsParser.parse(obsFile.getAbsolutePath());

                Map<String, List<Ephemeris>> allEph = new HashMap<>();
                double[] klobucharAlpha = null;
                double[] klobucharBeta = null;

                for (File navFile : navFiles) {
                    log("Parsing navigation file: " + navFile.getName());
                    RinexNavParser navParser = new RinexNavParser();
                    Map<String, List<Ephemeris>> navEph = navParser.parse(navFile.getAbsolutePath());

                    for (var entry : navEph.entrySet()) {
                        allEph.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                              .addAll(entry.getValue());
                    }
                    if (navParser.gpsAlpha != null) klobucharAlpha = navParser.gpsAlpha;
                    if (navParser.gpsBeta  != null) klobucharBeta  = navParser.gpsBeta;
                }

                log("Total satellites with ephemeris: " + allEph.size());
                log("Corrections: Sagnac=" + settings.enableSagnac
                    + " Tropo=" + settings.enableTropo
                    + " Klobuchar=" + settings.enableKlobuchar
                    + " IonoFree=" + settings.enableIonoFree
                    + " ElevWt=" + settings.enableElevWeighting);

                PositionSolver solver = new PositionSolver(allEph, settings);
                solver.setKlobucharParams(klobucharAlpha, klobucharBeta);

                List<PositionSolver.PosResult> results = new ArrayList<>();
                List<ObservationEpoch> resultEpochs = new ArrayList<>();
                int solved = 0;

                for (ObservationEpoch epoch : epochs) {
                    PositionSolver.PosResult pos = solver.solve(epoch);
                    results.add(pos);
                    resultEpochs.add(epoch);
                    if (pos.converged) {
                        solved++;
                        log(String.format("  %s -> (%.7f, %.7f, %.1f) nSat=%d",
                            epoch, pos.lat, pos.lon, pos.alt, pos.numSatsUsed));
                    } else {
                        log(String.format("  %s -> FAILED", epoch));
                    }
                }

                log(String.format("\nSolved: %d / %d epochs (%.1f%%)",
                    solved, epochs.size(), 100.0 * solved / Math.max(1, epochs.size())));

                if (solved == 0) {
                    log("\nNo epochs converged. Check that nav files match the observation time.");
                    SwingUtilities.invokeLater(() -> processButton.setEnabled(true));
                    return;
                }

                SwingUtilities.invokeAndWait(() -> {
                    JFileChooser saveChooser = new JFileChooser(obsFile.getParentFile());
                    String baseName = obsFile.getName().replaceAll("\\.[^.]+$", "");
                    saveChooser.setSelectedFile(new File(baseName + ".pos"));
                    saveChooser.setFileFilter(new FileNameExtensionFilter(
                        "Position Files (*.pos + *.posc)", "pos"));

                    if (saveChooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                        File chosen = saveChooser.getSelectedFile();
                        String base = chosen.getAbsolutePath().replaceAll("\\.[^.]+$", "");
                        try {
                            writeRtklibPos(base + ".pos", resultEpochs, results);
                            writeCustomPos(base + ".posc", resultEpochs, results);
                            log("\nRTKLIB file saved: " + base + ".pos");
                            log("Custom file saved: " + base + ".posc");
                        } catch (IOException ex) {
                            log("\nERROR writing output: " + ex.getMessage());
                        }
                    } else {
                        log("\nSave cancelled.");
                    }
                });

            } catch (Exception ex) {
                log("ERROR: " + ex.getMessage());
                ex.printStackTrace();
            } finally {
                System.setOut(origOut);
                System.setErr(origErr);
                SwingUtilities.invokeLater(() -> processButton.setEnabled(true));
            }
        }).start();
    }

    private void log(String msg) {
        System.out.println(msg);
    }

   private void writeRtklibPos(String path, List<ObservationEpoch> epochs,
                                 List<PositionSolver.PosResult> results) throws IOException {
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("% program   : rinex.MainGUI");
            pw.println("% solution  : Single");
            pw.println("%  GPST                  latitude(deg) longitude(deg)  height(m)   Q  ns   sdn(m)   sde(m)   sdu(m)  sdne(m)  sdeu(m)  sdun(m) age(s)  ratio");

            for (int i = 0; i < epochs.size(); i++) {
                ObservationEpoch ep = epochs.get(i);
                PositionSolver.PosResult p = results.get(i);

                int Q = p.converged ? 5 : 0;
                pw.printf("%04d/%02d/%02d %02d:%02d:%06.3f %14.9f %14.9f %10.4f %3d %3d %8.4f %8.4f %8.4f %8.4f %8.4f %8.4f %6.2f %8.1f%n",
                    ep.year, ep.month, ep.day, ep.hour, ep.minute, ep.second,
                    p.lat, p.lon, p.alt,
                    Q, p.numSatsUsed,
                    0.0, 0.0, 0.0,
                    0.0, 0.0, 0.0,
                    0.0, 0.0);
            }
        }
    }

    private void writeCustomPos(String path, List<ObservationEpoch> epochs,
                                 List<PositionSolver.PosResult> results) throws IOException {
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("% RINEX GNSS Position Solution (Custom Format)");
            pw.println("% Generated by rinex.MainGUI");
            pw.println("%");
            pw.printf("%% Epochs: %d total, %d converged%n",
                results.size(), results.stream().mapToInt(r -> r.converged ? 1 : 0).sum());
            pw.println("%");
            pw.println("% Year  Mon Day  Hr Min      Sec           ECEF_X           ECEF_Y           ECEF_Z      Lat_deg      Lon_deg   Height_m  nSat   PDOP    RMS  Conv");

            for (int i = 0; i < epochs.size(); i++) {
                ObservationEpoch ep = epochs.get(i);
                PositionSolver.PosResult p = results.get(i);

                pw.printf("%5d %3d %3d %3d %3d %10.4f %16.4f %16.4f %16.4f %12.7f %12.7f %10.3f %5d %6.2f %8.3f %5d%n",
                    ep.year, ep.month, ep.day, ep.hour, ep.minute, ep.second,
                    p.x, p.y, p.z,
                    p.lat, p.lon, p.alt,
                    p.numSatsUsed, p.pdop, p.residualRms,
                    p.converged ? 1 : 0);
            }
        }
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {}

        SwingUtilities.invokeLater(() -> {
            new MainGUI().setVisible(true);
        });
    }
}