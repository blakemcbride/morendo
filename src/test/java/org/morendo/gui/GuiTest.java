/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import javax.swing.table.DefaultTableModel;

/** The parts of the GUI that need no window (Bugs-03 7). */
public class GuiTest {

    // ---- 7.1: a row of a sorted table is not the same row of its data

    @Test
    public void aSortedTablesRowsLeadToTheirData() {
        DefaultTableModel data = new DefaultTableModel(new Object[] {"name"}, 0);
        for (String name : List.of("b", "d", "a", "c")) {
            data.addRow(new Object[] {name});
        }
        TableSorter sorter = new TableSorter(new TableMap());
        ((TableMap) sorter.getModel()).setModel(data);
        sorter.tableChanged(null);
        sorter.sortByColumn(0, false);
        List<Object> shown = new ArrayList<>();
        List<Object> selected = new ArrayList<>();
        for (int row = 0; row < 4; row++) {
            shown.add(sorter.getValueAt(row, 0));
            selected.add(data.getValueAt(sorter.modelRow(row), 0));
        }
        assertEquals(List.of("d", "c", "b", "a"), shown);
        assertEquals(shown, selected);
    }
}
