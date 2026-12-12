/*
 * Copyright 2002-2008 Peter Lin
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
package org.morendo.rete.functions.time;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.Date;

/**
 * Shared conversions for the time functions. Points in time are java.time.Instant; java.util.Date
 * and Calendar values from Java beans, numbers (epoch milliseconds) and ISO-8601 strings are
 * accepted as input as well.
 */
public abstract class AbstractTimeFunction {

    /** Epoch milliseconds of any supported representation. */
    protected long getMillisecondTime(Object date) {
        Instant instant = toInstant(date);
        if (instant != null) {
            return instant.toEpochMilli();
        }
        try {
            return Long.parseLong(String.valueOf(date));
        } catch (NumberFormatException e) {
            // nil, or text that is no time: the message was For input string: "nil"
            throw new IllegalArgumentException(
                    "expected a time, got " + org.morendo.rete.ConversionUtils.formatSlot(date));
        }
    }

    /** Converts a supported representation to an Instant, or null if it cannot be converted. */
    protected Instant toInstant(Object value) {
        if (value instanceof Instant instantValue) {
            return instantValue;
        } else if (value instanceof Date dateValue) {
            // not toInstant(): java.sql.Date and java.sql.Time refuse it
            return Instant.ofEpochMilli(dateValue.getTime());
        } else if (value instanceof Calendar calendarValue) {
            return (calendarValue).toInstant();
        } else if (value instanceof ZonedDateTime zonedDateTime) {
            return (zonedDateTime).toInstant();
        } else if (value instanceof Number number) {
            return Instant.ofEpochMilli((number).longValue());
        } else if (value instanceof CharSequence text) {
            // a string, or a symbol such as 2024-01-01T10:00:00Z
            return parse(text.toString());
        }
        return null;
    }

    /**
     * Parses an ISO-8601 instant ("2026-09-12T13:41:44Z"), an offset or zoned date-time, or a local
     * date-time (taken in the system time zone).
     */
    /** A whole-number argument (an amount of time), read through the engine. */
    protected static long amount(
            org.morendo.rete.Rete engine, org.morendo.rete.Parameter param, String function) {
        Object value = param.getValue(engine, org.morendo.rete.ValueType.OBJECT);
        if (value instanceof Number n) {
            return n.longValue();
        }
        try {
            return new java.math.BigDecimal(String.valueOf(value).trim()).longValue();
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(function + ": expected a number, got " + value);
        }
    }

    /**
     * An amount of a unit, in milliseconds: a fraction counts ((add-minutes 1.5 ?t) added one
     * minute).
     */
    protected static long amountMillis(
            org.morendo.rete.Rete engine,
            org.morendo.rete.Parameter param,
            String function,
            long unitMillis) {
        Object value = param.getValue(engine, org.morendo.rete.ValueType.OBJECT);
        java.math.BigDecimal number;
        try {
            number =
                    value instanceof java.math.BigDecimal bd
                            ? bd
                            : new java.math.BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(function + ": expected a number, got " + value);
        }
        return number.multiply(java.math.BigDecimal.valueOf(unitMillis))
                .setScale(0, java.math.RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** A time argument: one that is no time is an error (the add functions answered nothing). */
    protected Instant time(
            org.morendo.rete.Rete engine, org.morendo.rete.Parameter param, String function) {
        Object value = param.getValue(engine, org.morendo.rete.ValueType.OBJECT);
        Instant instant = toInstant(value);
        if (instant == null) {
            throw new IllegalArgumentException(function + ": expected a time, got " + value);
        }
        return instant;
    }

    /** ISO-8601 text as a time (without a zone, local time), or null when it is not one. */
    public static Instant parse(String text) {
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            // not an instant
        }
        try {
            return ZonedDateTime.parse(text).toInstant();
        } catch (DateTimeParseException e) {
            // not zoned
        }
        try {
            return LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant();
        } catch (DateTimeParseException e) {
            // not a local date and time
        }
        try {
            // a date alone is its start, in the system time zone
            return java.time.LocalDate.parse(text).atStartOfDay(ZoneId.systemDefault()).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** The instant in the system time zone, for calendar-field comparisons. */
    protected static ZonedDateTime zoned(Instant instant) {
        return instant.atZone(ZoneId.systemDefault());
    }
}
