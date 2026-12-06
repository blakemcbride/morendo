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
import org.morendo.rete.Symbol;
import org.morendo.rete.ValueType;

import java.math.BigDecimal;

/**
 * {@code (string-to-field <string>)}: reads the first field of the text as the parser would: a
 * number, a quoted string, TRUE/FALSE, nil, or a symbol.
 */
public class StringToFieldFunction implements Function {

    public static final String STRING_TO_FIELD = "string-to-field";

    public ValueType getReturnType() {
        return ValueType.OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        Object value = Boolean.FALSE;
        if (params != null && params.length == 1) {
            Object arg = params[0].getValue(engine, ValueType.STRING);
            Object field = field(arg == null ? "" : arg.toString());
            // the symbol EOF for a text without a field, as in CLIPS (it was the empty string)
            value = field == null ? Symbol.of("EOF") : field;
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        ret.addReturnValue(new DefaultReturnValue(ValueType.OBJECT, value));
        return ret;
    }

    /** The first field of the text, converted; null for no field. */
    public static Object field(String text) {
        java.util.List<Object> fields = fields(text, 1);
        return fields.isEmpty() ? null : fields.get(0);
    }

    /**
     * The fields of the text, as CLIPS reads them: a quoted text is a string (its escapes undone),
     * a number a number, TRUE and FALSE booleans, each of {@code ( ) & | ~} a symbol of its own,
     * any other word a symbol (nil included). A semicolon starts a comment.
     */
    public static java.util.List<Object> fields(String text) {
        return fields(text, Integer.MAX_VALUE);
    }

    private static java.util.List<Object> fields(String text, int most) {
        java.util.List<Object> fields = new java.util.ArrayList<>();
        int i = 0;
        int n = text.length();
        while (fields.size() < most) {
            while (i < n && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            if (text.charAt(i) == ';') {
                while (i < n && text.charAt(i) != '\n' && text.charAt(i) != '\r') {
                    i++;
                }
                continue;
            }
            if (text.charAt(i) == '"') {
                StringBuilder body = new StringBuilder();
                i++;
                while (i < n && text.charAt(i) != '"') {
                    if (text.charAt(i) == '\\' && i + 1 < n) {
                        i++;
                    }
                    body.append(text.charAt(i++));
                }
                i++;
                fields.add(body.toString());
                continue;
            }
            int start = i++;
            if (ALONE.indexOf(text.charAt(start)) < 0) {
                while (i < n && !endsWord(text.charAt(i))) {
                    i++;
                }
            }
            fields.add(word(text.substring(start, i)));
        }
        return fields;
    }

    /** The characters that are fields of their own. */
    private static final String ALONE = "()&|~";

    private static boolean endsWord(char c) {
        return Character.isWhitespace(c) || ALONE.indexOf(c) >= 0 || "\";<".indexOf(c) >= 0;
    }

    /** A word as a value: a number, a boolean or a symbol. */
    public static Object word(String token) {
        if ("TRUE".equals(token) || "true".equals(token)) {
            return Boolean.TRUE;
        } else if ("FALSE".equals(token) || "false".equals(token)) {
            return Boolean.FALSE;
        }
        if (token.matches("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?")) {
            try {
                BigDecimal number = new BigDecimal(token);
                // a float is one whatever its exponent (1.5e3 was an integer)
                return token.matches("[-+]?\\d+")
                        ? number
                        : org.morendo.rete.ConversionUtils.toFloat(number);
            } catch (NumberFormatException e) {
                return Symbol.of(token);
            }
        }
        return Symbol.of(token);
    }

    public String getName() {
        return STRING_TO_FIELD;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {String.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        return "(string-to-field <string>)\n the first field of the text as a number, string,"
                + " boolean or symbol.";
    }
}
