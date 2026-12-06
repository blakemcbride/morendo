package org.morendo.rete.measures;

import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.Rete;

import java.math.BigDecimal;
import java.util.List;

public class NinetyPercentMeasure implements AggregateMeasure {

    public static final String NINETY_PERCENT = "90-percentile";

    public NinetyPercentMeasure() {}

    protected BigDecimal calculate(Rete engine, Cube cube, List<BigDecimal> data) {
        if (data != null) {
            java.util.Collections.sort(data);
            return MeasureValues.percentile(data, 90);
        }
        return new BigDecimal(0);
    }

    public BigDecimal calculate(Rete engine, Cube cube, Object[] data, CubeBinding binding) {
        return this.calculate(engine, cube, MeasureValues.of(data, binding));
    }

    public String getDescription() {
        return "90th percentile of a given set of numbers";
    }

    public String getMeasureName() {
        return NINETY_PERCENT;
    }
}
