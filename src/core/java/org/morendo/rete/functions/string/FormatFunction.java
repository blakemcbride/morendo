/*
 * Copyright 2026 Blake McBride
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete.functions.string;

import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code (format <router> <format-string> <argument>*)}: formats with the CLIPS directives {@code
 * %d %u %x %o %f %e %g %s %c %n %r %t %v %%} (flags, widths and precisions as in C), writes the
 * text to the router unless it is {@code nil}, and returns it.
 */
public class FormatFunction implements Function {

    public static final String FORMAT = "format";

    /** Flags, width, precision and conversion; what stands for a conversion is checked later. */
    private static final Pattern DIRECTIVE =
            Pattern.compile("%([-+ 0#]*)(\\d*)(?:\\.(\\d*))?(.?)", Pattern.DOTALL);

    private static final int DEFAULT_PRECISION = 6;

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        String text = "";
        if (params != null && params.length >= 2) {
            String router = String.valueOf(params[0].getValue(engine, ValueType.STRING));
            boolean print = !"nil".equals(router) && !"null".equals(router);
            if (print && !engine.acceptsOutput(router)) {
                return answer("");
            }
            String pattern = String.valueOf(params[1].getValue(engine, ValueType.STRING));
            Object[] args = new Object[params.length - 2];
            for (int i = 0; i < args.length; i++) {
                args[i] = params[i + 2].getValue(engine, ValueType.OBJECT);
            }
            text = format(pattern, args);
            if (print) {
                engine.writeMessage(text, router);
            }
        }
        return answer(text);
    }

    private static ReturnVector answer(String text) {
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.STRING, text));
        return ret;
    }

    static String format(String pattern, Object[] args) {
        StringBuilder out = new StringBuilder();
        Matcher m = DIRECTIVE.matcher(pattern);
        int last = 0;
        int next = 0;
        while (m.find()) {
            out.append(pattern, last, m.start());
            last = m.end();
            String conversion = m.group(4);
            String control = m.end() - m.start() == 2 ? control(conversion) : null;
            if (control != null) {
                out.append(control);
                continue;
            }
            if (conversion.isEmpty() || !"duxofegsc".contains(conversion)) {
                // CLIPS reports it (it was printed as it is)
                throw new IllegalArgumentException("format: unknown directive " + m.group());
            }
            if (next >= args.length) {
                // CLIPS reports it (the directive printed nil)
                throw new IllegalArgumentException(
                        "format: no argument for the directive " + m.group());
            }
            Object arg = args[next++];
            String flags = m.group(1);
            // a point without digits is a precision of 0
            int precision =
                    m.group(3) == null ? -1 : m.group(3).isEmpty() ? 0 : number(m, m.group(3));
            String text =
                    switch (conversion) {
                        case "d", "u", "x", "o" ->
                                integer(
                                        numeric(m, arg).toBigInteger(),
                                        conversion,
                                        precision,
                                        flags);
                        case "f", "e", "g" ->
                                floating(numeric(m, arg), conversion, precision, flags);
                        case "c" -> String.valueOf(character(arg));
                        default -> {
                            String all = arg == null ? "nil" : text(arg);
                            yield precision >= 0 && precision < all.length()
                                    ? all.substring(0, precision)
                                    : all;
                        }
                    };
            // zeros fill a number, but not an integer whose digits the precision gives
            boolean zeros =
                    flags.contains("0")
                            && !"sc".contains(conversion)
                            && !(precision >= 0 && "duxo".contains(conversion));
            out.append(pad(text, flags, zeros, m.group(2).isEmpty() ? 0 : number(m, m.group(2))));
        }
        out.append(pattern.substring(last));
        if (next < args.length) {
            throw new IllegalArgumentException(
                    "format: " + args.length + " arguments for " + next + " directives");
        }
        return out.toString();
    }

    /** What the directives without an argument stand for; null for the others. */
    private static String control(String conversion) {
        return switch (conversion) {
            case "n" -> System.lineSeparator();
            case "r" -> "\r";
            case "t" -> "\t";
            case "v" -> "\u000b";
            case "%" -> "%";
            default -> null;
        };
    }

    /** A width or a precision. */
    private static int number(Matcher directive, String digits) {
        if (digits.length() > 6) {
            throw new IllegalArgumentException(
                    "format: " + digits + " is too large in " + directive.group());
        }
        return Integer.parseInt(digits);
    }

    /** The argument of a numeric directive; a string holding a number counts as one. */
    private static BigDecimal numeric(Matcher directive, Object arg) {
        try {
            return arg instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(arg).trim());
        } catch (NumberFormatException e) {
            // (it was taken for 0)
            throw new IllegalArgumentException(
                    "format: "
                            + directive.group()
                            + " takes a number, not "
                            + org.morendo.rete.ConversionUtils.formatSlot(arg));
        }
    }

    /** C's %d, %u, %x and %o: the last three print a negative number as its 64-bit complement. */
    private static String integer(
            BigInteger value, String conversion, int precision, String flags) {
        boolean signed = conversion.equals("d");
        BigInteger number = value;
        if (signed) {
            number = value.abs();
        } else if (value.signum() < 0) {
            number = value.add(BigInteger.ONE.shiftLeft((value.bitLength() / 64 + 1) * 64));
        }
        int radix = conversion.equals("x") ? 16 : conversion.equals("o") ? 8 : 10;
        // a precision of 0 prints a 0 as nothing
        String digits =
                precision == 0 && number.signum() == 0 && !(radix == 8 && flags.contains("#"))
                        ? ""
                        : number.toString(radix);
        digits = "0".repeat(Math.max(0, precision - digits.length())) + digits;
        if (flags.contains("#") && number.signum() != 0) {
            digits =
                    (radix == 16 ? "0x" : radix == 8 && !digits.startsWith("0") ? "0" : "")
                            + digits;
        }
        return signed ? sign(value.signum() < 0, flags) + digits : digits;
    }

    private static String sign(boolean negative, String flags) {
        return negative ? "-" : flags.contains("+") ? "+" : flags.contains(" ") ? " " : "";
    }

    /** C's %f, %e and %g, of the double nearest to the value. */
    private static String floating(
            BigDecimal value, String conversion, int precisionOrNone, String flags) {
        double nearest = value.doubleValue();
        BigDecimal exact = (Double.isInfinite(nearest) ? value : new BigDecimal(nearest)).abs();
        int precision = precisionOrNone < 0 ? DEFAULT_PRECISION : precisionOrNone;
        boolean alternative = flags.contains("#");
        String text;
        if (conversion.equals("f")) {
            text = fixed(exact, precision);
        } else if (conversion.equals("e")) {
            text = scientific(exact, precision);
        } else {
            // precision significant digits, %e below 1e-4 or from 10^precision, else %f
            precision = Math.max(precision, 1);
            int exponent = exponent(exact, precision);
            text =
                    exponent < -4 || exponent >= precision
                            ? scientific(exact, precision - 1)
                            : fixed(exact, precision - 1 - exponent);
            if (!alternative) {
                // trailing zeros removed
                int e = text.indexOf('e');
                String mantissa = e < 0 ? text : text.substring(0, e);
                if (mantissa.indexOf('.') >= 0) {
                    mantissa = mantissa.replaceAll("0+$", "").replaceAll("\\.$", "");
                }
                text = e < 0 ? mantissa : mantissa + text.substring(e);
            }
        }
        if (alternative && text.indexOf('.') < 0) {
            int e = text.indexOf('e');
            text = e < 0 ? text + "." : text.substring(0, e) + "." + text.substring(e);
        }
        return sign(value.signum() < 0, flags) + text;
    }

    private static String fixed(BigDecimal value, int precision) {
        return value.setScale(precision, RoundingMode.HALF_EVEN).toPlainString();
    }

    private static BigDecimal rounded(BigDecimal value, int digits) {
        return value.round(new MathContext(digits, RoundingMode.HALF_EVEN));
    }

    /** The decimal exponent of the value rounded to so many digits. */
    private static int exponent(BigDecimal value, int digits) {
        BigDecimal number = rounded(value, digits);
        return number.signum() == 0 ? 0 : number.precision() - number.scale() - 1;
    }

    private static String scientific(BigDecimal value, int precision) {
        int exponent = exponent(value, precision + 1);
        String mantissa =
                rounded(value, precision + 1)
                        .movePointLeft(exponent)
                        .setScale(precision, RoundingMode.HALF_EVEN)
                        .toPlainString();
        int size = Math.abs(exponent);
        return mantissa + (exponent < 0 ? "e-" : "e+") + (size < 10 ? "0" : "") + size;
    }

    /** A text to a width: left with -, zeros after the sign (and 0x), else spaces before it. */
    private static String pad(String text, String flags, boolean zeros, int width) {
        if (text.length() >= width) {
            return text;
        }
        String fill = " ".repeat(width - text.length());
        if (flags.contains("-")) {
            return text + fill;
        } else if (zeros) {
            int start = "+- ".indexOf(text.charAt(0)) >= 0 ? 1 : 0;
            start += text.startsWith("0x", start) ? 2 : 0;
            return text.substring(0, start) + fill.replace(' ', '0') + text.substring(start);
        }
        return fill + text;
    }

    private static String text(Object value) {
        if (value instanceof Object[] list) {
            StringBuilder buf = new StringBuilder();
            for (Object v : list) {
                if (buf.length() > 0) {
                    buf.append(' ');
                }
                buf.append(org.morendo.rete.ConversionUtils.printText(v));
            }
            return buf.toString();
        }
        // as printout writes it: TRUE and FALSE (they were true and false), 1500.0
        return org.morendo.rete.ConversionUtils.printText(value);
    }

    private static char character(Object arg) {
        if (arg instanceof Number n) {
            return (char) n.intValue();
        }
        String s = String.valueOf(arg);
        return s.isEmpty() ? ' ' : s.charAt(0);
    }

    public String getName() {
        return FORMAT;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String.class, String.class, Object[].class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(format <router> <format-string> <argument>*)\n"
                + " formats with %d %u %x %o %f %e %g %s %c %n %r %t %v; writes to the router"
                + " unless it is nil, and returns the text.";
    }
}
