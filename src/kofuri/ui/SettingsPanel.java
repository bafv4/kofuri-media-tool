package kofuri.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;

import kofuri.core.CompareOptions;
import kofuri.core.FieldDef;
import kofuri.core.FieldDef.RecType;
import kofuri.core.Layout;

/** 比較対象項目・照合キー項目の設定画面。 */
public final class SettingsPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    private final List<FieldDef> fields = new ArrayList<>();
    private CompareOptions opt = CompareOptions.defaults();
    private final Model model = new Model();

    public SettingsPanel() {
        super(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        for (FieldDef f : Layout.ALL) {
            if (f.rec == RecType.END || f.name.equals("データ区分")) continue;
            fields.add(f);
        }
        JTable table = new JTable(model);
        table.setRowHeight(table.getRowHeight() + 6);
        table.getColumnModel().getColumn(1).setPreferredWidth(180);
        table.getTableHeader().setReorderingAllowed(false);

        JLabel note = new JLabel("<html>「比較する」のチェックを外した項目は新旧で値が違っても差異としません（既定: 自由使用欄＝顧客番号、ダミー欄）。"
                + "<br>「照合キー」は新旧のデータレコードを対応付ける項目です（並び順には依存しません）。"
                + "<br>※「振替結果反映」では、振替結果コードとトレーラの振替済／不能欄は自動的に比較対象外になります。</html>");
        JButton reset = new JButton("既定値に戻す");
        reset.addActionListener(e -> {
            opt = CompareOptions.defaults();
            model.fireTableDataChanged();
        });
        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        south.add(reset);
        add(note, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);
    }

    /** 現在の設定を返す。照合キーが未選択の場合は例外。 */
    public CompareOptions toOptions() {
        if (opt.keys.isEmpty()) {
            throw new IllegalStateException("比較設定: 照合キーを1項目以上選択してください。");
        }
        return opt.copy();
    }

    private final class Model extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final String[] cols = {"レコード", "項目", "位置", "桁数", "属性", "比較する", "照合キー"};

        @Override
        public int getRowCount() {
            return fields.size();
        }

        @Override
        public int getColumnCount() {
            return cols.length;
        }

        @Override
        public String getColumnName(int c) {
            return cols[c];
        }

        @Override
        public Class<?> getColumnClass(int c) {
            return c >= 5 ? Boolean.class : c == 2 || c == 3 ? Integer.class : String.class;
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return c == 5 || (c == 6 && fields.get(r).rec == RecType.DATA);
        }

        @Override
        public Object getValueAt(int r, int c) {
            FieldDef f = fields.get(r);
            switch (c) {
                case 0: return f.rec.label;
                case 1: return f.name;
                case 2: return f.offset + 1;
                case 3: return f.length;
                case 4: return f.numeric ? "数字" : "文字";
                case 5: return opt.compared.contains(f);
                default: return opt.keys.contains(f);
            }
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            FieldDef f = fields.get(r);
            boolean on = Boolean.TRUE.equals(v);
            if (c == 5) {
                if (on) opt.compared.add(f);
                else {
                    opt.compared.remove(f);
                    opt.keys.remove(f); // 比較しない項目はキーにできない
                }
            } else if (c == 6) {
                if (on) {
                    opt.keys.add(f);
                    opt.compared.add(f);
                } else {
                    opt.keys.remove(f);
                }
            }
            fireTableRowsUpdated(r, r);
        }
    }
}
