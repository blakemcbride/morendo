package org.morendo.rete;

import java.io.Serializable;

/**
 * A CLIPS symbol: a word written without quotes ({@code red}, {@code nil}, {@code crlf}), as
 * opposed to a string ({@code "red"}), which is a {@link String}. Symbols print without quotes,
 * {@code eq} tells a symbol from a string of the same text, and {@code symbolp}, {@code stringp},
 * {@code implode$} and {@code explode$} follow CLIPS. Pattern matching still treats a symbol and a
 * string of the same text as equal ({@link Evaluate#key}), so a pattern written {@code (name
 * iceman)} matches a Java bean whose property is the string "iceman".
 *
 * <p>Asking a parameter for {@link ValueType#STRING} gives a symbol's name, so a function that
 * takes a name or a text accepts either.
 *
 * @param name the text of the symbol
 */
public record Symbol(String name) implements CharSequence, Comparable<Symbol>, Serializable {

    private static final long serialVersionUID = 1L;

    /** The symbol nil. */
    public static final Symbol NIL = new Symbol(Constants.NIL_SYMBOL);

    public Symbol {
        java.util.Objects.requireNonNull(name, "name");
    }

    /** The symbol with this text. */
    public static Symbol of(String name) {
        return Constants.NIL_SYMBOL.equals(name) ? NIL : new Symbol(name);
    }

    /** Whether the value is nil: null or the symbol nil. */
    public static boolean isNil(Object value) {
        return value == null || NIL.equals(value);
    }

    /** Whether the value is the symbol with this text. */
    public static boolean is(Object value, String name) {
        return value instanceof Symbol s && s.name.equals(name);
    }

    /**
     * The value with a symbol replaced by its name (a list's symbols too), for Java code and
     * functions that take text: anything else is returned as it is.
     */
    public static Object toJava(Object value) {
        if (NIL.equals(value)) {
            // nothing, to Java (it was the string "nil", which a bean property then held)
            return null;
        }
        if (value instanceof Symbol s) {
            return s.name;
        }
        if (value instanceof Object[] list) {
            Object[] copy = null;
            for (int i = 0; i < list.length; i++) {
                if (list[i] instanceof Symbol s) {
                    if (copy == null) {
                        copy = list.clone();
                    }
                    copy[i] = NIL.equals(s) ? null : s.name;
                }
            }
            return copy != null ? copy : list;
        }
        return value;
    }

    @Override
    public String toString() {
        return this.name;
    }

    @Override
    public int length() {
        return this.name.length();
    }

    @Override
    public char charAt(int index) {
        return this.name.charAt(index);
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return this.name.subSequence(start, end);
    }

    @Override
    public int compareTo(Symbol other) {
        return this.name.compareTo(other.name);
    }
}
