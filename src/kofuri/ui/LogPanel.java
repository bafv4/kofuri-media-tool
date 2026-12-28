package kofuri.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import kofuri.core.Log;

/** ログ表示画面。どのスレッドからでも書き込める。 */
public final class LogPanel extends JPanel implements Log {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JTextPane pane = new JTextPane();
    private final JCheckBox autoScroll = new JCheckBox("自動スクロール", true);
    private final SimpleAttributeSet info = new SimpleAttributeSet();
    private final SimpleAttributeSet warn = new SimpleAttributeSet();
    private final SimpleAttributeSet error = new SimpleAttributeSet();

    public LogPanel() {
        super(new BorderLayout(0, 4));
        pane.setEditable(false);
        pane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        StyleConstants.setForeground(info, new Color(0x202020));
        StyleConstants.setForeground(warn, new Color(0x9A5B00));
        StyleConstants.setForeground(error, new Color(0xB00020));
        StyleConstants.setBold(error, true);

        JButton clear = new JButton("クリア");
        clear.addActionListener(e -> pane.setText(""));
        JButton save = new JButton("ログを保存…");
        save.addActionListener(e -> save());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        bar.add(save);
        bar.add(clear);
        bar.add(autoScroll);
        add(bar, BorderLayout.NORTH);
        add(new JScrollPane(pane), BorderLayout.CENTER);
    }

    @Override
    public void log(Level level, String message) {
        String line = LocalDateTime.now().format(TS) + " [" + level.label + "] " + message + "\n";
        SwingUtilities.invokeLater(() -> {
            StyledDocument doc = pane.getStyledDocument();
            try {
                doc.insertString(doc.getLength(), line,
                        level == Level.ERROR ? error : level == Level.WARN ? warn : info);
            } catch (BadLocationException ex) {
                throw new IllegalStateException(ex);
            }
            if (autoScroll.isSelected()) pane.setCaretPosition(doc.getLength());
        });
    }

    private void save() {
        JFileChooser fc = new JFileChooser(System.getProperty("user.dir"));
        fc.setDialogTitle("ログの保存先");
        fc.setSelectedFile(new java.io.File("kofuri-tool-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".log"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File f = fc.getSelectedFile();
        if (f.exists() && JOptionPane.showConfirmDialog(this, f.getName() + " は既に存在します。上書きしますか？", "確認",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            Files.write(f.toPath(), pane.getText().getBytes(StandardCharsets.UTF_8));
            log(Level.INFO, "ログを保存しました: " + f.getAbsolutePath());
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "ログを保存できませんでした: " + ex.getMessage(), "エラー",
                    JOptionPane.ERROR_MESSAGE);
        }
    }
}
