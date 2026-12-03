/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.rete;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * @author Peter Lin
 *     <p>Basic implementation of ReturnVector used by functions to return the results.
 */
public class DefaultReturnVector implements ReturnVector {

    /** */
    protected List<ReturnValue> items = new ArrayList<>(2);

    /** */
    public DefaultReturnVector() {
        super();
    }

    public void clear() {
        this.getItems().clear();
    }

    /** Current implementation returns the size of the list */
    public int size() {
        return this.getItems().size();
    }

    /** the implementation returns itself, since ReturnVector extends Iterator interface. */
    public Iterator<ReturnValue> getIterator() {
        return getItems().iterator();
    }

    /**
     * Return the first item in the vector
     *
     * @return
     */
    public ReturnValue firstReturnValue() {
        return this.getItems().get(0);
    }

    public void addReturnValue(ReturnValue val) {
        getItems().add(val);
    }

    public String toString() {
        Iterator<ReturnValue> itr = getIterator();
        StringBuilder sb = new StringBuilder();
        while (itr.hasNext()) {
            ReturnValue rval = itr.next();
            // a function may hand back a null item; it must not end the caller's thread
            sb.append(rval == null ? "nil" : rval.getStringValue()).append('\n');
        }
        return sb.toString();
    }

    public List<ReturnValue> getItems() {
        return items;
    }
}
