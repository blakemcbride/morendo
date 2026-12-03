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

import java.math.BigDecimal;

/** Argument handling shared by the string functions. */
final class Texts {

    private Texts() {}

    /**
     * A position or length argument as an int, a value beyond an int clamped to its range (int
     * conversion wrapped 3000000000 to a negative number).
     */
    static int index(Object value) {
        BigDecimal number =
                value instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(value).trim());
        if (number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            return Integer.MAX_VALUE;
        } else if (number.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) < 0) {
            return Integer.MIN_VALUE;
        }
        return number.intValue();
    }

    /** The first n characters of the text (all of it when shorter, none when n is not positive). */
    static String prefix(String text, int n) {
        int length = text.codePointCount(0, text.length());
        return n >= length ? text : text.substring(0, text.offsetByCodePoints(0, Math.max(n, 0)));
    }
}
