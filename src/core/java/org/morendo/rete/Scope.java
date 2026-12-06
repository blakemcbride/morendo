/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://ruleml-dev.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

/**
 * @author pete
 */
public interface Scope {
    Object getBindingValue(Object key);

    void setBindingValue(String name, Object value);

    /** Takes back what (bind) gave the variable: it has its first value again, or none. */
    void unbind(String name);

    /** True when (bind) gave the variable a value in this scope. */
    default boolean isRebound(String name) {
        return false;
    }

    /** False when nothing in this scope binds the variable: no pattern and no (bind). */
    default boolean isBound(String name) {
        return true;
    }
}
