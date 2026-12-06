/*
 * Copyright 2002-2009 Peter Lin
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
package org.morendo.rete.measures;

import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.Rete;

import java.math.BigDecimal;

public class SumMeasure implements AggregateMeasure {

    public static final String SUM = "sum";

    public SumMeasure() {}

    /** */
    public BigDecimal calculate(Rete engine, Cube cube, Object[] data, CubeBinding binding) {
        return MeasureValues.of(data, binding).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String getMeasureName() {
        return SUM;
    }

    public String getDescription() {
        return "Sum will add up the values and return a BigDecimal result";
    }
}
