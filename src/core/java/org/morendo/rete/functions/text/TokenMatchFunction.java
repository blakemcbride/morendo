package org.morendo.rete.functions.text;

import org.morendo.rete.BoundParam;
import org.morendo.rete.DefaultReturnValue;
import org.morendo.rete.DefaultReturnVector;
import org.morendo.rete.Function;
import org.morendo.rete.Parameter;
import org.morendo.rete.Rete;
import org.morendo.rete.ReturnVector;
import org.morendo.rete.ValueParam;
import org.morendo.rete.ValueType;

/**
 * Function takes a string and Set<String> of tokens. It will return the total match count. For
 * example, say you want to see if the response in a chat has words related to a topic.
 *
 * <p>the text of their response is the first parameter. The second parameter is a Set<String> of
 * the language specific tokens for the topic. The function will count how many matches are in the
 * chat response
 *
 * @author peter
 */
public class TokenMatchFunction implements Function {

    /** */
    public static final String TOKENMATCH = "token-match";

    public TokenMatchFunction() {}

    public ValueType getReturnType() {
        return ValueType.INTEGER_OBJECT;
    }

    public ReturnVector executeFunction(Rete engine, Parameter[] params) {
        int total = 0;
        if (params != null && params.length == 2) {
            Object text = params[1].getValue(engine, ValueType.OBJECT);
            // punctuation out (the old character class was malformed)
            String rawText =
                    text == null ? "" : text.toString().replaceAll("[.,!?():`^\\[\\]]", "");
            Object words = params[0].getValue(engine, ValueType.OBJECT);
            Iterable<?> list =
                    words instanceof java.util.Collection<?> c
                            ? c
                            : words instanceof Object[] a
                                    ? java.util.Arrays.asList(a)
                                    : java.util.List.of();
            for (Object word : list) {
                total += occurrences(rawText, String.valueOf(word));
            }
        }
        DefaultReturnVector ret = new DefaultReturnVector();
        DefaultReturnValue rv = new DefaultReturnValue(ValueType.INTEGER_OBJECT, total);
        ret.addReturnValue(rv);
        return ret;
    }

    /**
     * How many times a word occurs in a text, without overlaps. (The old loop restarted from an
     * index relative to the rest of the text, so it could cycle forever.)
     */
    static int occurrences(String text, String word) {
        if (word.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + word.length())) {
            count++;
        }
        return count;
    }

    public String getName() {
        return TOKENMATCH;
    }

    public Class<?>[] getParameter() {
        return new Class<?>[] {ValueParam.class, BoundParam.class, ValueParam.class};
    }

    public String toPPString(Parameter[] params, int indents) {
        if (params != null && params.length > 0) {
            StringBuilder buf = new StringBuilder();
            return buf.toString();
        } else {
            return "(token-match <set> <string>)";
        }
    }
}
