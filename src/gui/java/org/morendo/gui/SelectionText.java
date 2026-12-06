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

import org.morendo.rete.BaseSlot;
import org.morendo.rete.ConversionUtils;
import org.morendo.rete.CubeFact;
import org.morendo.rete.Fact;
import org.morendo.rete.MultiSlot;
import org.morendo.rete.Template;
import org.morendo.rete.ValueType;

/** What the tabs show below their table for the selected row. */
public final class SelectionText {

    private SelectionText() {}

    /** A fact, one slot on a line. */
    public static String of(Fact fact) {
        if (fact instanceof CubeFact) {
            return fact.toFactString(); // its slots have no values, only names
        }
        StringBuilder text = new StringBuilder();
        text.append("f-").append(fact.getFactId());
        text.append(" (").append(fact.getDeftemplate().getName());
        for (BaseSlot slot : fact.getDeftemplate().getAllSlots()) {
            String value = ConversionUtils.formatSlot(fact.getSlotValue(slot.getId()));
            text.append("\n    (").append(slot.getName());
            text.append(value.isEmpty() ? "" : " ").append(value).append(')');
        }
        return text.append("\n)").toString();
    }

    /**
     * A template, one slot on a line; a cube's slots, its dimensions and measures, have no type.
     */
    public static String of(String name, Template template) {
        StringBuilder text = new StringBuilder("(").append(name);
        for (BaseSlot slot : template.getAllSlots()) {
            text.append("\n    (").append(slot instanceof MultiSlot ? "multislot " : "slot ");
            text.append(slot.getName());
            ValueType type = slot.getValueType();
            if (!(slot instanceof MultiSlot) && type != null && type != ValueType.OBJECT) {
                text.append(" (type ").append(ConversionUtils.getTypeName(type)).append(')');
            }
            text.append(')');
        }
        return text.append("\n)").toString();
    }
}
