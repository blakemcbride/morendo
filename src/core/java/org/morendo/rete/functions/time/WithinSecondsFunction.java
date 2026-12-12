/*
 * Copyright 2002-2010 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete.functions.time;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Function will compare two dates down to the minute. That means it will lop off the seconds and
 * milliseconds. This makes it handy for time comparisons that don't need full millisecond
 * precision. An example would be to group facts by minute.
 *
 * @author Peter Lin
 */
public class WithinSecondsFunction extends AbstractTimeFunction implements Function {

    /** */
    public static final String WITHIN_SECONDS = "within-seconds";

    public WithinSecondsFunction() {
        super();
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Boolean eval = Boolean.FALSE;
        // the wrong number of arguments answered nothing, or FALSE
        org.morendo.rete.functions.Arguments.exactly(params, 3, getName());
        if (params != null && params.length == 3) {
            long interval = amount(engine, params[0], getName());
            Instant date1 = this.toInstant(params[1].getValue(engine, ValueType.OBJECT));
            Instant date2 = this.toInstant(params[2].getValue(engine, ValueType.OBJECT));
            if (date1 != null && date2 != null) {
                // at most interval units apart, in either order (only a later second time was
                // taken: (within-minutes 4 (add-minutes 2 ?t) ?t) was FALSE)
                Instant earlier = date1.isBefore(date2) ? date1 : date2;
                Instant later = date1.isBefore(date2) ? date2 : date1;
                eval = !later.isAfter(earlier.plus(interval, ChronoUnit.SECONDS));
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, eval);
        ret.addReturnValue(rv);
        return ret;
    }

    public String getName() {
        return WITHIN_SECONDS;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {Instant.class, Instant.class};
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(within-seconds <date> <date>)";
    }
}
