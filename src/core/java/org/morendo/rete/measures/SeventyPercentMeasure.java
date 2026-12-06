package org.morendo.rete.measures;

import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.Rete;

import java.math.BigDecimal;
import java.util.List;

public class SeventyPercentMeasure implements AggregateMeasure {

    public static final String SEVENTY_PERCENT = "70-percentile";

    public SeventyPercentMeasure() {}

    protected BigDecimal calculate(Rete engine, Cube cube, List<BigDecimal> data) {
        if (data != null) {
            java.util.Collections.sort(data);
            return MeasureValues.percentile(data, 70);
        }
        return new BigDecimal(0);
    }

    public BigDecimal calculate(Rete engine, Cube cube, Object[] data, CubeBinding binding) {
        return this.calculate(engine, cube, MeasureValues.of(data, binding));
    }

    public String getDescription() {
        return "70th percentile of a given set of numbers";
    }

    public String getMeasureName() {
        return SEVENTY_PERCENT;
    }
}
