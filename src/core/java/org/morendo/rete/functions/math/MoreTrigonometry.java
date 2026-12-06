package org.morendo.rete.functions.math;

import org.morendo.rete.Function;
import org.morendo.rete.ValueType;
import org.morendo.rete.functions.SimpleFunction;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * The rest of CLIPS's trigonometric functions: the reciprocal ones, their inverses, the inverse
 * hyperbolic ones, {@code atan2} and the conversions between degrees, radians and grads.
 */
final class MoreTrigonometry {

    /** A divisor nearer to 0 than this is taken for 0, as in CLIPS: (csc (pi)) is an error. */
    private static final double SMALLEST = 1e-15;

    private MoreTrigonometry() {}

    static List<Function> functions() {
        return List.of(
                of("sec", "secant", x -> inverse(Math.cos(x))),
                of("csc", "cosecant", x -> inverse(Math.sin(x))),
                of("cot", "cotangent", x -> inverse(Math.tan(x))),
                of("sech", "hyperbolic secant", x -> inverse(Math.cosh(x))),
                of("csch", "hyperbolic cosecant", x -> inverse(Math.sinh(x))),
                of("coth", "hyperbolic cotangent", x -> inverse(Math.tanh(x))),
                of("asec", "arc secant", x -> Math.acos(inverse(x))),
                of("acsc", "arc cosecant", x -> Math.asin(inverse(x))),
                of("acot", "arc cotangent", x -> x == 0 ? Math.PI / 2 : Math.atan(1 / x)),
                of("asinh", "hyperbolic arc sine", MoreTrigonometry::asinh),
                of("acosh", "hyperbolic arc cosine", MoreTrigonometry::acosh),
                of("atanh", "hyperbolic arc tangent", MoreTrigonometry::atanh),
                of("asech", "hyperbolic arc secant", x -> acosh(inverse(x))),
                of("acsch", "hyperbolic arc cosecant", x -> asinh(inverse(x))),
                of("acoth", "hyperbolic arc cotangent", x -> atanh(inverse(x))),
                of("deg-rad", "degrees in radians", x -> x * Math.PI / 180),
                of("rad-deg", "radians in degrees", x -> x * 180 / Math.PI),
                of("deg-grad", "degrees in grads", x -> x / 0.9),
                of("grad-deg", "grads in degrees", x -> x * 0.9),
                new SimpleFunction(
                        "atan2",
                        ValueType.BIG_DECIMAL,
                        "(atan2 <y> <x>)\n The angle of the point (x, y) in radians.",
                        (engine, params) -> {
                            if (params.length != 2) {
                                throw new IllegalArgumentException("atan2: expected two numbers");
                            }
                            double y = Numbers.of(engine, params[0], "atan2").doubleValue();
                            double x = Numbers.of(engine, params[1], "atan2").doubleValue();
                            return Numbers.finite(
                                    x == 0 && y == 0 ? Double.NaN : Math.atan2(y, x), "atan2");
                        }));
    }

    private static Function of(String name, String what, DoubleUnaryOperator operator) {
        return new SimpleFunction(
                name,
                ValueType.BIG_DECIMAL,
                "(" + name + " <number>)\n The " + what + ".",
                (engine, params) -> {
                    if (params.length != 1) {
                        throw new IllegalArgumentException(name + ": expected one number");
                    }
                    double value = Numbers.of(engine, params[0], name).doubleValue();
                    return Numbers.finite(operator.applyAsDouble(value), name);
                });
    }

    /** 1/x; not a number, which the caller reports, where x is 0. */
    private static double inverse(double x) {
        return Math.abs(x) < SMALLEST ? Double.NaN : 1 / x;
    }

    private static double asinh(double x) {
        double a = Math.abs(x);
        return Math.copySign(Math.log1p(a + a * (a / (1 + Math.hypot(a, 1)))), x);
    }

    private static double acosh(double x) {
        return x < 1 ? Double.NaN : Math.log(x + Math.sqrt(x - 1) * Math.sqrt(x + 1));
    }

    private static double atanh(double x) {
        return Math.abs(x) >= 1 ? Double.NaN : 0.5 * Math.log1p(2 * x / (1 - x));
    }
}
