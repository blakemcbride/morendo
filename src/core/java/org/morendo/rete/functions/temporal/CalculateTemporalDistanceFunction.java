package org.morendo.rete.functions.temporal;

import org.morendo.rete.Constants;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Template;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class CalculateTemporalDistanceFunction implements Function {

    /** */
    public static final String CALCULATE_DISTANCE = "calculate-temporal-distance";

    public CalculateTemporalDistanceFunction() {
        super();
    }

    /**
     * Sets the distance of the templates the rules of the current module use and reports it: on the
     * terminal or, given its name, in a file. A file of rules named before that is loaded first.
     * (Both names were ignored, and nothing was reported.)
     */
    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        int count = params == null ? 0 : params.length;
        boolean successful =
                count < 2
                        || engine.loadRuleset(
                                params[0].getValue(engine, ValueType.STRING).toString());
        if (successful) {
            StringBuilder report = new StringBuilder();
            for (Template template :
                    new TemporalCalculation()
                            .calculateDistance(engine, engine.getCurrentFocus().getAllRules())) {
                report.append(template.getName())
                        .append(" temporal distance: ")
                        .append(template.getTemporalDistance())
                        .append(" ms");
                if (template.getNonTemporalRules()) {
                    report.append("; rules without temporal elements use it too");
                }
                report.append(Constants.LINEBREAK);
            }
            if (count == 0) {
                engine.writeMessage(report.toString());
            } else {
                write(report, params[count - 1].getValue(engine, ValueType.STRING).toString());
            }
        }
        DefaultReturnVector rv = new DefaultReturnVector();
        rv.addReturnValue(new DefaultReturnValue(ValueType.BOOLEAN_OBJECT, successful));
        return rv;
    }

    private static void write(CharSequence report, String file) {
        try {
            Files.writeString(Path.of(file), report);
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    CALCULATE_DISTANCE + ": cannot write " + file + ": " + e);
        }
    }

    public String getName() {
        return CALCULATE_DISTANCE;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, ValueParam.class};
    }

    public ValueType getReturnType() {
        return ValueType.BOOLEAN_OBJECT;
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(calculate-temporal-distance [[<rules file>] <output file>])";
    }
}
