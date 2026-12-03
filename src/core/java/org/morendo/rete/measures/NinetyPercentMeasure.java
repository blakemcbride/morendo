package org.morendo.rete.measures;

import org.morendo.rete.Cube;
import org.morendo.rete.CubeBinding;
import org.morendo.rete.Index;
import org.morendo.rete.Rete;

import java.math.BigDecimal;
import java.util.ArrayList;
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
        if (data != null) {
            ArrayList<BigDecimal> values = new ArrayList<>();
            for (int idx = 0; idx < data.length; idx++) {
                Index facts = (Index) data[idx];
                BigDecimal value =
                        MeasureValues.decimal(
                                facts.getFacts()[binding.getLeftRow()].getSlotValue(
                                        binding.getLeftIndex()));
                values.add(value);
            }
            return this.calculate(engine, cube, values);
        } else {
            return new BigDecimal(0);
        }
    }

    public String getDescription() {
        return "90th percentile of a given set of numbers";
    }

    public String getMeasureName() {
        return NINETY_PERCENT;
    }
}
