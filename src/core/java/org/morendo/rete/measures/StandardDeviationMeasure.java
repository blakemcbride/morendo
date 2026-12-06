/*
 * Copyright 2002-2010 Jamocha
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
import java.math.RoundingMode;
import java.util.List;

public class StandardDeviationMeasure implements AggregateMeasure {

    public static final String STANDARD_DEVIATION = "stdev";

    public StandardDeviationMeasure() {
        super();
    }

    public BigDecimal calculate(Rete engine, Cube cube, Object[] data, CubeBinding binding) {
        return this.calculate(engine, cube, MeasureValues.of(data, binding));
    }

    /**
     * The current implementation uses the following equation for standard deviation. s2 = S(x -
     * m)2/N x - data value m - mean N - number of data elements S - the set of s2 - deviation
     * squared
     *
     * @param engine
     * @param cube
     * @param data
     * @return
     */
    protected BigDecimal calculate(Rete engine, Cube cube, List<BigDecimal> data) {
        if (data.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal average = MeasureValues.average(data);
        BigDecimal sum = BigDecimal.ZERO;
        for (BigDecimal number : data) {
            sum = sum.add(number.subtract(average).pow(2));
        }
        BigDecimal dev = sum.divide(new BigDecimal(data.size()), 20, RoundingMode.DOWN);
        // a decimal square root (new BigDecimal(Math.sqrt(...)) printed every bit of the double)
        return dev.sqrt(java.math.MathContext.DECIMAL64);
    }

    public String getDescription() {
        return "Returns the standard deviation for a given dataset.";
    }

    public String getMeasureName() {
        return STANDARD_DEVIATION;
    }
}
