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
 * @author Peter Lin
 *     <p>LinkedActivationList is a container for LinkedActivation. It provdes the logic for
 *     modifying a LinkedList created from LinkedActivation. Null values are not permitted, and are
 *     silently ignored. Generally speaking, it doesn't make sense to add a null activation to the
 *     agenda.
 */
public class LinkedActivationList extends AbstractActivationList {

    /** */
    private int count = 0;

    private LinkedActivation first = null;

    private LinkedActivation last = null;

    public LinkedActivationList() {}

    public Activation nextActivation() {
        if (lazy) {
            if (this.count == 0) {
                return null;
            } else {
                LinkedActivation left = this.last;
                LinkedActivation right = this.last.getPrevious();
                while (right != null) {
                    if (this.stratey.compare(left, right) < 1) {
                        left = right;
                    }
                    right = right.getPrevious();
                }
                if (left == this.first) {
                    this.first = left.getNext();
                } else if (left == this.last) {
                    this.last = left.getPrevious();
                }
                left.remove();
                this.count--;
                return left;
            }
        } else {
            if (this.count > 1) {
                LinkedActivation r = this.last;
                this.last = r.getPrevious();
                this.count--;
                r.remove();
                return r;
            } else if (this.count == 1) {
                LinkedActivation r = this.last;
                this.last = null;
                this.first = null;
                this.count--;
                return r;
            } else {
                return null;
            }
        }
    }

    public void addActivation(Activation act) {
        if (act instanceof LinkedActivation newact) {
            if (lazy) {
                if (count == 0) {
                    this.first = newact;
                    this.last = newact;
                } else {
                    this.last.setNext(newact);
                    this.last = newact;
                }
                this.count++;
            } else {
                if (this.count > 0) {
                    quickSort(newact);
                } else if (count == 0) {
                    this.first = newact;
                    this.last = newact;
                }
                this.count++;
            }
        }
    }

    /**
     * the sort method uses binary search to find the correct insertion point for the new
     * activation. It's much faster than the brute force method.
     *
     * @param newact
     */
    public void quickSort(LinkedActivation newact) {
        // the list is kept in ascending order, the activation to fire next last: walk back from
        // the end to the first activation the new one does not rank below, and insert after it
        // (the old binary search linked new activations in on one side only, so the list lost
        // entries and fired in the wrong order)
        LinkedActivation cur = this.last;
        while (cur != null && this.stratey.compare(newact, cur) < 0) {
            cur = cur.getPrevious();
        }
        if (cur == null) {
            newact.setNext(this.first);
            this.first = newact;
        } else if (cur == this.last) {
            this.last.setNext(newact);
            this.last = newact;
        } else {
            LinkedActivation after = cur.getNext();
            newact.setNext(after);
            cur.setNext(newact);
        }
    }

    /**
     * method will loop for the given count and return the item before it. for example: 1 2 3 4 5 6
     * If I pass a count of 2 and item #6. it will return #4.
     *
     * @param count
     * @param start
     * @return
     */
    protected LinkedActivation goUp(int count, LinkedActivation start) {
        LinkedActivation rt = start;
        for (int idx = 0; idx < count; idx++) {
            rt = rt.getPrevious();
        }
        return rt;
    }

    /**
     * method will loop for the given count and return the item after it. for example: 1 2 3 4 5 6
     * If I pass a count of 2 and item #1. it will return #3.
     *
     * @param count
     * @param start
     * @return
     */
    protected LinkedActivation goDown(int count, LinkedActivation start) {
        LinkedActivation rt = start;
        for (int idx = 0; idx < count; idx++) {
            rt = rt.getNext();
        }
        return rt;
    }

    /**
     * removeActivation will check to see if the activation is the first or last before removing it.
     */
    public Activation removeActivation(Activation act) {
        if (act instanceof LinkedActivation lact) {
            if (this.first != lact && lact.getPrevious() == null && lact.getNext() == null) {
                // not in this list (an activation recorded but never queued): nothing to do
                return act;
            }
            if (first == lact) {
                this.first = lact.getNext();
            }
            if (this.last == lact) {
                this.last = lact.getPrevious();
            }
            this.count--;
            lact.remove();
        }
        return act;
    }

    public boolean isAscendingOrder() {
        return true;
    }

    /**
     * Repeats the choice nextActivation makes, on a copy: the lazy list scans from the end for the
     * activation the strategy ranks first, the sorted list is taken from the end.
     */
    public java.util.List<Activation> activations() {
        java.util.List<Activation> order = new java.util.ArrayList<>(this.count);
        if (this.lazy) {
            java.util.List<LinkedActivation> pending = new java.util.ArrayList<>(this.count);
            for (LinkedActivation act = this.first; act != null; act = act.getNext()) {
                pending.add(act);
            }
            while (!pending.isEmpty()) {
                int pick = pending.size() - 1;
                for (int i = pick - 1; i >= 0; i--) {
                    if (this.stratey == null
                            || this.stratey.compare(pending.get(pick), pending.get(i)) < 1) {
                        pick = i;
                    }
                }
                order.add(pending.remove(pick));
            }
        } else {
            for (LinkedActivation act = this.last; act != null; act = act.getPrevious()) {
                order.add(act);
            }
        }
        return order;
    }

    public int size() {
        return this.count;
    }

    public boolean isEmpty() {
        return this.count == 0;
    }

    /**
     * the current implementation iterates over the LinkedActivations from the start until it finds
     * a match. If it doesn't find a match, the method returns false.
     */
    public boolean contains(Object o) {
        boolean contain = false;
        LinkedActivation act = first;
        while (act != null) {
            if (o == act) {
                contain = true;
                break;
            } else {
                act = act.getNext();
            }
        }
        return contain;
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
    }

    public Object set(int index, Object activation) {
        if (index < this.count && activation != null) {
            LinkedActivation act = this.first;
            for (int idx = 0; idx <= count; idx++) {
                act = act.getNext();
            }
            // now we are at the index point
            LinkedActivation pre = act.getPrevious();
            LinkedActivation nxt = act.getNext();
            pre.setNext((LinkedActivation) activation);
            nxt.setPrevious((LinkedActivation) activation);
            act.remove();
        }
        return activation;
    }

    /**
     * Current implemenation will return the index of the activation, if it is in the LinkedList. If
     * activation isn't in the list, the method returns -1.
     */
    public int indexOf(Object activation) {
        int index = -1;
        LinkedActivation la = this.first;
        LinkedActivation match = null;
        while (la != null) {
            index++;
            if (la == activation) {
                match = la;
                break;
            } else {
                la = la.getNext();
            }
        }
        if (match != null) {
            return index;
        } else {
            return -1;
        }
    }

    /** method will clone the list and make a copy of the activations */
    public ActivationList clone() {
        final LinkedActivationList la = new LinkedActivationList();
        la.lazy = this.lazy;
        la.stratey = this.stratey;
        // a copy of every activation, linked in the same order (it used to dereference the
        // next of the last one, which is null)
        for (LinkedActivation current = this.first; current != null; current = current.getNext()) {
            LinkedActivation copy = current.clone();
            if (la.first == null) {
                la.first = copy;
            } else {
                la.last.setNext(copy);
            }
            la.last = copy;
            la.count++;
        }
        return la;
    }
}
