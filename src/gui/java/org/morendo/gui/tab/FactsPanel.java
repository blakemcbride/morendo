/**
 * Copyright 2007 Karl-Heinz Krempels, Alexander Wilden
 *
 * <p>Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 * <p>http://jamocha.sourceforge.net/
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.morendo.gui.tab;

import org.morendo.gui.EngineCommands;
import org.morendo.gui.JamochaGui;
import org.morendo.gui.TableMap;
import org.morendo.gui.TableSorter;
import org.morendo.gui.editor.FactEditor;
import org.morendo.gui.icons.IconLoader;
import org.morendo.rete.BaseSlot;
import org.morendo.rete.Fact;
import org.morendo.rete.ValueType;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.swing.JButton;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.event.ListSelectionEvent;
import javax.swing.event.ListSelectionListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumnModel;

/**
 * This Panel shows all facts currently in the Jamocha engine. You can assert new facts or retract
 * existing ones.
 *
 * @author Karl-Heinz Krempels <krempels@cs.rwth-aachen.de>
 * @author Alexander Wilden <october.rust@gmx.de>
 */
@SuppressWarnings("serial") // Swing components are never serialized here
public final class FactsPanel extends AbstractJamochaPanel
        implements ActionListener, ListSelectionListener {

    private JSplitPane pane;

    private JTable factsTable;

    /** Between the table and the data: a row of the table is not a row of the data. */
    private TableSorter sorter;

    private FactsTableModel dataModel;

    private JButton reloadButton;

    private JButton assertButton;

    private JTextArea dumpArea;

    public FactsPanel(JamochaGui gui) {
        super(gui);
        setLayout(new BorderLayout());

        dataModel = new FactsTableModel();
        sorter = new TableSorter(new TableMap());
        ((TableMap) sorter.getModel()).setModel(dataModel);
        factsTable = new JTable(sorter);
        sorter.addMouseListenerToHeaderInTable(factsTable);

        factsTable.setShowHorizontalLines(true);
        factsTable.setRowSelectionAllowed(true);
        factsTable.getTableHeader().setReorderingAllowed(false);
        factsTable
                .getTableHeader()
                .setToolTipText(
                        "Click to sort ascending. Click while pressing the shift-key down to sort"
                                + " descending");
        factsTable.getSelectionModel().addListSelectionListener(this);
        dumpArea = new JTextArea();
        dumpArea.setLineWrap(true);
        dumpArea.setWrapStyleWord(true);
        dumpArea.setEditable(false);
        dumpArea.setFont(new Font("Courier", Font.PLAIN, 12));

        pane =
                new JSplitPane(
                        JSplitPane.VERTICAL_SPLIT,
                        new JScrollPane(factsTable),
                        new JScrollPane(dumpArea));
        add(pane, BorderLayout.CENTER);
        pane.setDividerLocation(gui.getPreferences().getInt("facts.dividerlocation", 300));
        reloadButton = new JButton("Reload Facts", IconLoader.getImageIcon("database_refresh"));
        reloadButton.addActionListener(this);
        assertButton = new JButton("Assert Fact", IconLoader.getImageIcon("database_add"));
        assertButton.addActionListener(this);
        JPanel buttonPanel = new JPanel();
        buttonPanel.setLayout(new FlowLayout(FlowLayout.RIGHT, 5, 1));
        buttonPanel.add(reloadButton);
        buttonPanel.add(assertButton);
        add(buttonPanel, BorderLayout.PAGE_END);

        initPopupMenu();
    }

    private void initFactsList() {
        EngineCommands.read(
                gui.getEngine(),
                engine -> new ArrayList<>(engine.getAllFacts()),
                facts -> {
                    dataModel.setFacts(facts);
                    TableColumnModel columns = factsTable.getColumnModel();
                    columns.getColumn(0).setPreferredWidth(50);
                    columns.getColumn(1).setPreferredWidth(factsTable.getWidth() - 50);
                });
    }

    private void initPopupMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem retractItem =
                new JMenuItem(
                        "Retract selected Fact(s)", IconLoader.getImageIcon("database_delete"));
        retractItem.addMouseListener(
                new MouseAdapter() {
                    public void mouseReleased(MouseEvent event) {
                        int[] selCols = factsTable.getSelectedRows();
                        // through the router thread, which owns the engine (not on the EDT)
                        StringBuilder ids = new StringBuilder();
                        for (int i = 0; i < selCols.length; ++i) {
                            Long value = (Long) sorter.getValueAt(selCols[i], 0);
                            ids.append(' ').append(value.longValue());
                        }
                        if (ids.length() > 0) {
                            runCommand("(retract" + ids + ")", () -> initFactsList());
                        }
                    }
                });
        menu.add(retractItem);
        factsTable.setComponentPopupMenu(menu);
    }

    public void setFocus() {
        super.setFocus();
        initFactsList();
    }

    public void close() {
        gui.getPreferences().putInt("facts.dividerlocation", pane.getDividerLocation());
    }

    public void settingsChanged() {}

    public void actionPerformed(ActionEvent event) {
        if (event.getSource().equals(reloadButton)) {
            initFactsList();
        } else if (event.getSource().equals(assertButton)) {
            FactEditor editor = new FactEditor(gui.getEngine());
            editor.setStringChannel(gui.getStringChannel());
            editor.init();
        }
    }

    private final class FactsTableModel extends AbstractTableModel {

        private List<Fact> facts = Collections.emptyList();

        private void setFacts(List<Fact> facts) {
            this.facts = facts;
            fireTableDataChanged();
        }

        @Override
        public String getColumnName(int column) {
            switch (column) {
                case 0:
                    return "ID";
                case 1:
                    return "Fact";
                default:
                    return null;
            }
        }

        public int getColumnCount() {
            return 2;
        }

        public boolean isCellEditable(int row, int col) {
            return false;
        }

        public Class<?> getColumnClass(int aColumn) {
            if (aColumn == 0) return java.lang.Number.class;
            else if (aColumn == 1) return java.lang.String.class;
            else return Class.class;
        }

        public int getRowCount() {
            return facts.size();
        }

        public Fact getRow(int row) {
            return facts.get(row);
        }

        public Object getValueAt(int row, int column) {
            Fact fact = getRow(row);
            switch (column) {
                case 0:
                    return fact.getFactId();
                case 1:
                    return fact.toFactString();
            }
            return null;
        }
    }

    public void valueChanged(ListSelectionEvent arg0) {
        if (arg0.getSource() == factsTable.getSelectionModel()) {
            StringBuilder buffer = new StringBuilder();
            if (factsTable.getSelectedColumnCount() == 1 && factsTable.getSelectedRow() > -1) {
                Fact fact = dataModel.getRow(sorter.modelRow(factsTable.getSelectedRow()));
                if (fact != null) {
                    buffer.append("f-" + fact.getFactId() + "(" + fact.getDeftemplate().getName());
                    BaseSlot[] slots = fact.getDeftemplate().getAllSlots();
                    for (BaseSlot slot : slots) {
                        buffer.append("\n    (" + slot.getName() + " ");
                        if (slot.getValueType() == ValueType.ARRAY) {
                            // Just turn the array into a string
                            buffer.append(
                                    Arrays.toString((Object[]) fact.getSlotValue(slot.getId())));
                        } else {
                            String value = fact.getSlotValue(slot.getId()).toString();
                            if (!value.equals("")) buffer.append(value);
                        }
                        buffer.append(")");
                    }
                    buffer.append("\n)");
                }
            }
            dumpArea.setText(buffer.toString());
        }
    }
}
