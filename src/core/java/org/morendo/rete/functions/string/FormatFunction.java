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
import java.util.ArrayList;
import java.util.IllegalFormatException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code (format <router> <format-string> <argument>*)}: formats with the CLIPS directives {@code
 * %d %x %o %f %e %g %s %c %n %%} (widths and precisions as in C), writes the text to the router
 * unless it is {@code nil}, and returns it.
 */
public class FormatFunction implements Function {

    public static final String FORMAT = "format";

    private static final Pattern DIRECTIVE =
            Pattern.compile("%([-+ 0#]*)(\\d*)(?:\\.(\\d+))?([dfegscnxo%])");

    public ValueType getReturnType() {
        return ValueType.STRING;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        String text = "";
        if (params != null && params.length >= 2) {
            Object router = params[0].getValue(engine, ValueType.STRING);
            String pattern = String.valueOf(params[1].getValue(engine, ValueType.STRING));
            Object[] args = new Object[params.length - 2];
            for (int i = 0; i < args.length; i++) {
                args[i] = params[i + 2].getValue(engine, ValueType.OBJECT);
            }
            text = format(pattern, args);
            if (router != null && !"nil".equals(router)) {
                engine.writeMessage(text, router.toString());
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.STRING, text));
        return ret;
    }

    /** Translates the directives to {@link String#format} and coerces each argument to its type. */
    static String format(String pattern, Object[] args) {
        StringBuilder java = new StringBuilder();
        List<Object> coerced = new ArrayList<>();
        Matcher m = DIRECTIVE.matcher(pattern);
        int last = 0;
        int next = 0;
        while (m.find()) {
            // a % that starts no directive is text (it made the whole format an error)
            java.append(pattern.substring(last, m.start()).replace("%", "%%"));
            last = m.end();
            char conversion = m.group(4).charAt(0);
            if (conversion == '%' || conversion == 'n') {
                java.append('%').append(conversion);
                continue;
            }
            if (next >= args.length) {
                // CLIPS reports it (the directive printed nil)
                throw new IllegalArgumentException(
                        "format: no argument for the directive " + m.group());
            }
            Object arg = args[next++];
            String flags = m.group(1);
            String width = m.group(2);
            String precision = m.group(3) == null ? "" : "." + m.group(3);
            switch (conversion) {
                case 'd', 'x', 'o' -> {
                    // %x and %o, hexadecimal and octal as in C (they were format errors)
                    coerced.add(arg instanceof Number n ? n.longValue() : parseLong(arg));
                    java.append('%').append(flags).append(width).append(conversion);
                }
                case 'g' -> {
                    // C's %g, not Java's: the shorter of %f and %e, trailing zeros removed
                    // ((format nil "%g" 0.5) was 0.500000)
                    double value = arg instanceof Number n ? n.doubleValue() : parseDouble(arg);
                    coerced.add(pad(general(value, flags, m.group(3)), flags, width));
                    java.append("%s");
                }
                case 'f', 'e' -> {
                    coerced.add(arg instanceof Number n ? n.doubleValue() : parseDouble(arg));
                    java.append('%')
                            .append(flags)
                            .append(width)
                            .append(precision)
                            .append(conversion);
                }
                case 'c' -> {
                    coerced.add(character(arg));
                    java.append('%').append(flags).append(width).append('c');
                }
                default -> {
                    coerced.add(arg == null ? "nil" : text(arg));
                    java.append('%').append(flags).append(width).append(precision).append('s');
                }
            }
        }
        java.append(pattern.substring(last).replace("%", "%%"));
        try {
            return String.format(java.toString(), coerced.toArray());
        } catch (IllegalFormatException e) {
            return "format error: " + e.getMessage();
        }
    }

    /** C's %g: precision significant digits, %e below 1e-4 or from 10^precision, else %f. */
    static String general(double value, String flags, String precisionText) {
        if (!Double.isFinite(value)) {
            return String.valueOf(value);
        }
        int precision = precisionText == null ? 6 : Math.max(Integer.parseInt(precisionText), 1);
        int exponent = 0;
        if (value != 0) {
            BigDecimal rounded = new BigDecimal(value).round(new java.math.MathContext(precision));
            exponent = rounded.precision() - rounded.scale() - 1;
        }
        String text =
                exponent < -4 || exponent >= precision
                        ? String.format("%." + (precision - 1) + "e", value)
                        : String.format("%." + (precision - 1 - exponent) + "f", value);
        if (!flags.contains("#")) {
            int e = text.indexOf('e');
            String mantissa = e < 0 ? text : text.substring(0, e);
            if (mantissa.indexOf('.') >= 0) {
                mantissa = mantissa.replaceAll("0+$", "").replaceAll("\\.$", "");
            }
            text = e < 0 ? mantissa : mantissa + text.substring(e);
        }
        if (!text.startsWith("-")) {
            if (flags.contains("+")) {
                text = "+" + text;
            } else if (flags.contains(" ")) {
                text = " " + text;
            }
        }
        return text;
    }

    /** A number's text to a width: left with -, zeros after the sign with 0, else spaces. */
    private static String pad(String text, String flags, String widthText) {
        int width = widthText.isEmpty() ? 0 : Integer.parseInt(widthText);
        if (text.length() >= width) {
            return text;
        }
        String fill = " ".repeat(width - text.length());
        if (flags.contains("-")) {
            return text + fill;
        } else if (flags.contains("0") && Character.isDigit(text.charAt(text.length() - 1))) {
            int sign = text.startsWith("-") || text.startsWith("+") || text.startsWith(" ") ? 1 : 0;
            return text.substring(0, sign) + fill.replace(' ', '0') + text.substring(sign);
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

    private static long parseLong(Object arg) {
        try {
            return new BigDecimal(String.valueOf(arg).trim()).longValue();
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double parseDouble(Object arg) {
        try {
            return Double.parseDouble(String.valueOf(arg).trim());
        } catch (NumberFormatException e) {
            return 0.0;
        }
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
        return "(format <router> <format-string> <argument>*)\n formats with %d %x %o %f %e %g %s"
                + " %c %n; writes to the router unless it is nil, and returns the text.";
    }
}
