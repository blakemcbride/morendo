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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

/**
 * @author Peter Lin
 *     <p>LinkedActivationList is a container for LinkedActivation. It provdes the logic for
 *     modifying a LinkedList created from LinkedActivation. Null values are not permitted, and are
 *     silently ignored. Generally speaking, it doesn't make sense to add a null activation to the
 *     agenda.
 *     <p>The linked list keeps the activations in the order they came. With a strategy whose order
 *     never changes ({@link Strategy#isFixed}, the built-in ones) they are also kept sorted: at
 *     once, or when the next one is asked for if the list is lazy. With any other strategy the list
 *     is searched for the next one each time.
 */
public class LinkedActivationList extends AbstractActivationList {

    /** */
    private int count = 0;

    private LinkedActivation first = null;

    private LinkedActivation last = null;

    /** The number of activations that came so far. */
    private long arrivals = 0;

    /** Ascending: the one to fire next is last. Of two that rank the same the earlier one fires. */
    private final Comparator<LinkedActivation> order =
            (left, right) -> {
                int rank = this.stratey.compare(left, right);
                return rank != 0 ? rank : Long.compare(right.getArrival(), left.getArrival());
            };

    private final TreeSet<LinkedActivation> sorted = new TreeSet<>(this.order);

    /** The activations not sorted yet, and some that have been taken off the agenda since. */
    private final List<LinkedActivation> unsorted = new ArrayList<>();

    public LinkedActivationList() {}

    /** Everything is to be sorted again: the strategy or a rule's salience changed. */
    @Override
    public void setStrategy(Strategy strat) {
        super.setStrategy(strat);
        this.sorted.clear();
        this.unsorted.clear();
        if (isFixed()) {
            for (LinkedActivation act = this.first; act != null; act = act.getNext()) {
                this.unsorted.add(act);
            }
        }
    }

    private boolean isFixed() {
        return this.stratey != null && this.stratey.isFixed();
    }

    private void sort() {
        for (LinkedActivation act : this.unsorted) {
            if (isQueued(act)) {
                this.sorted.add(act);
            }
        }
        this.unsorted.clear();
    }

    /** Whether the activation is in this list (one recorded but never queued is in none). */
    private boolean isQueued(LinkedActivation act) {
        return this.first == act || act.getPrevious() != null;
    }

    public Activation nextActivation() {
        if (this.count == 0) {
            return null;
        }
        LinkedActivation next;
        if (isFixed()) {
            sort();
            do {
                next = this.sorted.pollLast();
            } while (!isQueued(next));
        } else {
            next = this.last;
            for (LinkedActivation act = next.getPrevious(); act != null; act = act.getPrevious()) {
                if (this.stratey == null || this.stratey.compare(next, act) < 1) {
                    next = act;
                }
            }
        }
        removeActivation(next);
        return next;
    }

    public void addActivation(Activation act) {
        if (act instanceof LinkedActivation newact) {
            newact.setArrival(this.arrivals++);
            if (this.count == 0) {
                this.first = newact;
            } else {
                this.last.setNext(newact);
            }
            this.last = newact;
            this.count++;
            if (isFixed()) {
                this.unsorted.add(newact);
                if (!this.lazy) {
                    sort();
                }
            }
        }
    }

    /**
     * removeActivation will check to see if the activation is the first or last before removing it.
     */
    public Activation removeActivation(Activation act) {
        if (act instanceof LinkedActivation lact && isQueued(lact)) {
            if (this.first == lact) {
                this.first = lact.getNext();
            }
            if (this.last == lact) {
                this.last = lact.getPrevious();
            }
            this.count--;
            lact.remove();
            this.sorted.remove(lact);
            if (this.count == 0) {
                this.unsorted.clear();
            }
        }
        return act;
    }

    public boolean isAscendingOrder() {
        return true;
    }

    /** Repeats the choices nextActivation makes, on a copy. */
    public List<Activation> activations() {
        List<LinkedActivation> pending = new ArrayList<>(this.count);
        for (LinkedActivation act = this.first; act != null; act = act.getNext()) {
            pending.add(act);
        }
        if (isFixed()) {
            pending.sort(this.order.reversed());
            return new ArrayList<>(pending);
        }
        List<Activation> result = new ArrayList<>(this.count);
        while (!pending.isEmpty()) {
            int pick = pending.size() - 1;
            for (int i = pick - 1; i >= 0; i--) {
                if (this.stratey == null
                        || this.stratey.compare(pending.get(pick), pending.get(i)) < 1) {
                    pick = i;
                }
            }
            result.add(pending.remove(pick));
        }
        return result;
    }

    public int size() {
        return this.count;
    }

    public boolean isEmpty() {
        return this.count == 0;
    }

    /**
     * Iterate over the LinkedList and null the references to previous and next in the
     * LinkedActivation
     */
    public void clear() {
        while (this.first != null) {
            LinkedActivation la = this.first;
            this.first = la.getNext();
            la.remove();
        }
        this.last = null;
        this.count = 0;
        this.sorted.clear();
        this.unsorted.clear();
    }

    /** method will clone the list and make a copy of the activations */
    public ActivationList clone() {
        LinkedActivationList la = new LinkedActivationList();
        la.lazy = this.lazy;
        la.stratey = this.stratey;
        for (LinkedActivation act = this.first; act != null; act = act.getNext()) {
            la.addActivation(act.clone());
        }
        return la;
    }
}
