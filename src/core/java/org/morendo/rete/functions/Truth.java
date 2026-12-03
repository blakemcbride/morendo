package org.morendo.rete.functions;

import org.morendo.rete.FunctionParam2;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.Symbol;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * CLIPS truth: every value is true except FALSE. Since strings and symbols are one type here, the
 * text FALSE (in any case) is false as well; so is the absence of a value (an unbound variable or a
 * function that answers nothing).
 */
public final class Truth {

    private Truth() {}

    /** Whether a value counts as true in a condition. */
    public static boolean isTrue(Object value) {
        if (value == null) {
            return false;
        } else if (value instanceof Boolean b) {
            return b;
        } else if (value instanceof ReturnVector rv) {
            return rv.size() > 0 && isTrue(rv.firstReturnValue().getValue());
        } else if (value instanceof Symbol s) {
            // as in CLIPS only the symbol FALSE is false: a string "FALSE" is true
            return !s.name().equals("FALSE");
        }
        return true;
    }

    /** The truth of the first value a function returned. */
    public static boolean isTrue(ReturnVector rv) {
        return rv != null && rv.size() > 0 && isTrue(rv.firstReturnValue().getValue());
    }

    /**
     * The value of a condition argument: a literal as written, a call's first result (the call
     * keeps the facts it was given, as in a test element), or a variable's value.
     */
    public static Object value(Rete engine, Parameter param) {
        if (param instanceof ValueParam) {
            return param.getValue();
        } else if (param instanceof FunctionParam2 call) {
            call.setEngine(engine);
            call.lookUpFunction();
            ReturnVector rv = (ReturnVector) call.getValue();
            return rv == null || rv.size() == 0 ? null : rv.firstReturnValue().getValue();
        }
        return param.getValue(engine, ValueType.OBJECT);
    }

    /** Whether a condition argument is true. */
    public static boolean isTrue(Rete engine, Parameter param) {
        return isTrue(value(engine, param));
    }
}
