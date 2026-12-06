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

/**
 * Median is the value in the middle of a set of numbers. It is different than mean, which is
 * commonly known as average. If the list has an even number of elements, the median is the average
 * of the two center values. If the size is odd, the median is the value in the middle.
 *
 * @author Peter Lin
 */
public class MedianMeasure implements AggregateMeasure {

    public static final String MEDIAN = "median";

    public MedianMeasure() {}

    protected BigDecimal calculate(Rete engine, Cube cube, List<BigDecimal> data) {
        if (data != null && !data.isEmpty()) {
            java.util.Collections.sort(data);
            int middle = data.size() / 2;
            if (data.size() % 2 == 1) {
                return data.get(middle);
            }
            return data.get(middle)
                    .add(data.get(middle - 1))
                    .divide(new BigDecimal(2), 30, RoundingMode.DOWN);
        }
        return new BigDecimal(0);
    }

    /** Method extracts the values and call an internal protected method to calculate the median */
    public BigDecimal calculate(Rete engine, Cube cube, Object[] data, CubeBinding binding) {
        return this.calculate(engine, cube, MeasureValues.of(data, binding));
    }

    public String getDescription() {
        return "Median is the value in the middle of a dataset.";
    }

    public String getMeasureName() {
        return MEDIAN;
    }
}
