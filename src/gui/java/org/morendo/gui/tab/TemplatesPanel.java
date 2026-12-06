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
import org.morendo.gui.editor.TemplateEditor;
import org.morendo.gui.icons.IconLoader;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.Module;
import org.morendo.rete.MultiSlot;
import org.morendo.rete.Slot;
import org.morendo.rete.Template;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedList;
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
 * This Panel shows all Templates of all Modules currently in the Engine. You can add new Templates
 * or delete old ones.
 *
 * @author Karl-Heinz Krempels <krempels@cs.rwth-aachen.de>
 * @author Alexander Wilden <october.rust@gmx.de>
 * @version 0.01
 */
@SuppressWarnings("serial") // Swing components are never serialized here
public final class TemplatesPanel extends AbstractJamochaPanel
        implements ListSelectionListener, ActionListener {

    private JSplitPane pane;

    private JTable templatesTable;

    /** Between the table and the data: a row of the table is not a row of the data. */
    private TableSorter sorter;

    private TemplatesTableModel dataModel;

    private JButton reloadButton;

    private JButton createNewButton;

    private JTextArea dumpArea;

    public TemplatesPanel(JamochaGui gui) {
        super(gui);
        setLayout(new BorderLayout());

        dataModel = new TemplatesTableModel();
        sorter = new TableSorter(new TableMap());
        ((TableMap) sorter.getModel()).setModel(dataModel);
        templatesTable = new JTable(sorter);
        sorter.addMouseListenerToHeaderInTable(templatesTable);

        templatesTable.setShowHorizontalLines(true);
        templatesTable.setRowSelectionAllowed(true);
        templatesTable.getTableHeader().setReorderingAllowed(false);
        templatesTable
                .getTableHeader()
                .setToolTipText(
                        "Click to sort ascending. Click while pressing the shift-key down to sort"
                                + " descending");
        templatesTable.getSelectionModel().addListSelectionListener(this);
        dumpArea = new JTextArea();
        dumpArea.setLineWrap(true);
        dumpArea.setWrapStyleWord(true);
        dumpArea.setEditable(false);
        dumpArea.setFont(new Font("Courier", Font.PLAIN, 12));

        pane =
                new JSplitPane(
                        JSplitPane.VERTICAL_SPLIT,
                        new JScrollPane(templatesTable),
                        new JScrollPane(dumpArea));
        add(pane, BorderLayout.CENTER);
        pane.setDividerLocation(gui.getPreferences().getInt("facts.dividerlocation", 300));
        reloadButton = new JButton("Reload Templates", IconLoader.getImageIcon("arrow_refresh"));
        reloadButton.addActionListener(this);
        createNewButton = new JButton("Create new Template", IconLoader.getImageIcon("brick_add"));
        createNewButton.addActionListener(this);
        JPanel buttonPanel = new JPanel();
        buttonPanel.setLayout(new FlowLayout(FlowLayout.RIGHT, 5, 1));
        buttonPanel.add(reloadButton);
        buttonPanel.add(createNewButton);
        add(buttonPanel, BorderLayout.PAGE_END);

        initPopupMenu();
    }

    private void initTemplatesList() {
        EngineCommands.read(
                gui.getEngine(),
                engine -> {
                    List<ExtTemplate> templates = new LinkedList<>();
                    for (Module module : engine.getWorkingMemory().getModules()) {
                        for (Template template : module.getTemplates()) {
                            templates.add(new ExtTemplate(template, module));
                        }
                    }
                    return templates;
                },
                templates -> {
                    dataModel.setTemplates(templates);
                    TableColumnModel columns = templatesTable.getColumnModel();
                    columns.getColumn(0).setPreferredWidth(100);
                    columns.getColumn(1).setPreferredWidth(templatesTable.getWidth() - 100);
                });
    }

    private void initPopupMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem removeItem =
                new JMenuItem(
                        "Remove selected Template(s)", IconLoader.getImageIcon("brick_delete"));
        removeItem.addMouseListener(
                new MouseAdapter() {
                    public void mouseReleased(MouseEvent event) {
                        int[] selCols = templatesTable.getSelectedRows();
                        // through the router thread, which owns the engine (not on the EDT);
                        // undeftemplate also refuses a template in use
                        StringBuilder commands = new StringBuilder();
                        for (int i = 0; i < selCols.length; ++i) {
                            String modName = (String) sorter.getValueAt(selCols[i], 0);
                            String name = (String) sorter.getValueAt(selCols[i], 1);
                            commands.append("(undeftemplate " + modName + "::" + name + ")\n");
                        }
                        if (commands.length() > 0) {
                            runCommand(commands.toString(), () -> initTemplatesList());
                        }
                    }
                });
        menu.add(removeItem);
        templatesTable.setComponentPopupMenu(menu);
    }

    public void setFocus() {
        super.setFocus();
        initTemplatesList();
    }

    public void close() {
        gui.getPreferences().putInt("templates.dividerlocation", pane.getDividerLocation());
    }

    public void settingsChanged() {}

    public void actionPerformed(ActionEvent event) {
        if (event.getSource().equals(reloadButton)) {
            initTemplatesList();
        } else if (event.getSource().equals(createNewButton)) {
            TemplateEditor editor = new TemplateEditor(gui.getEngine());
            editor.setStringChannel(gui.getStringChannel());
            editor.init();
        }
    }

    private final class TemplatesTableModel extends AbstractTableModel {

        private List<ExtTemplate> templates = new LinkedList<>();

        private void setTemplates(List<ExtTemplate> templates) {
            this.templates = templates;
            fireTableDataChanged();
        }

        @Override
        public String getColumnName(int column) {
            switch (column) {
                case 0:
                    return "Module";
                case 1:
                    return "Template";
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
            if (aColumn == 0) return java.lang.String.class;
            else if (aColumn == 1) return java.lang.String.class;
            else return Class.class;
        }

        public int getRowCount() {
            return templates.size();
        }

        public ExtTemplate getRow(int row) {
            return templates.get(row);
        }

        public Object getValueAt(int row, int column) {
            ExtTemplate template = getRow(row);
            switch (column) {
                case 0:
                    return template.getModule().getModuleName();
                case 1:
                    return template.getTemplate().getName();
            }
            return null;
        }
    }

    private class ExtTemplate {

        private Template template;

        private Module module;

        private ExtTemplate(Template template, Module module) {
            this.template = template;
            this.module = module;
        }

        private Template getTemplate() {
            return template;
        }

        private Module getModule() {
            return module;
        }
    }

    public void valueChanged(ListSelectionEvent arg0) {
        if (arg0.getSource() == templatesTable.getSelectionModel()) {
            StringBuilder buffer = new StringBuilder();
            if (templatesTable.getSelectedColumnCount() == 1
                    && templatesTable.getSelectedRow() > -1) {
                ExtTemplate template =
                        dataModel.getRow(sorter.modelRow(templatesTable.getSelectedRow()));
                if (template != null) {
                    buffer.append(
                            "("
                                    + template.getModule().getModuleName()
                                    + "::"
                                    + template.getTemplate().getName());
                    Slot[] slots = (Slot[]) template.getTemplate().getAllSlots();
                    for (Slot slot : slots) {
                        buffer.append("\n    (");
                        if (slot instanceof MultiSlot)
                            buffer.append("multislot " + slot.getName() + ")");
                        else {
                            buffer.append(
                                    "slot "
                                            + slot.getName()
                                            + " (type "
                                            + ConversionUtils.getTypeName(slot.getValueType())
                                            + ") )");
                        }
                    }
                    buffer.append("\n)");
                }
            }
            dumpArea.setText(buffer.toString());
        }
    }
}
